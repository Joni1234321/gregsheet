$ErrorActionPreference = 'Stop'
$Root = Split-Path $PSScriptRoot
# Set MONIFACTORY_DIR if the modpack lives somewhere else.
$Game = if ($env:MONIFACTORY_DIR) { $env:MONIFACTORY_DIR.TrimEnd('\') } else { Join-Path $env:USERPROFILE 'curseforge\minecraft\Instances\Monifactory' }
$Mods = Join-Path $Game 'mods'
$Java = (Get-ChildItem (Join-Path $Root '.tools') -Directory -Filter 'jbrsdk-17*' | Select-Object -First 1).FullName
if (-not $Java) { throw 'The Java 17 kit is missing from the .tools folder.' }
if (-not (Test-Path $Mods)) { throw "Could not find your Monifactory mods folder: $Mods" }

function Get-RunningGame {
    Get-CimInstance Win32_Process -Filter "Name='javaw.exe' or Name='java.exe'" |
        Where-Object { $_.CommandLine -and $_.CommandLine.Replace('/', '\') -match ([regex]::Escape($Game) + '(\\|"|\s|$)') } | Select-Object -First 1
}

function Build-Mod {
    $env:JAVA_HOME = $Java
    Push-Location $Root
    try {
        Write-Host 'Building...'
        & .\gradlew.bat --no-daemon --console=plain -q reobfJar | Out-Host
        if ($LASTEXITCODE -ne 0) { throw 'The build failed, so nothing was changed.' }
    } finally { Pop-Location }
    $version = (Select-String -Path (Join-Path $Root 'gradle.properties') -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value.Trim()
    $jar = Join-Path $Root "build\libs\gtcalcboard-1.20.1-$version.jar"
    if (-not (Test-Path $jar)) { throw "The build finished but $jar is missing." }
    $jar
}

function Get-InstalledJar {
    $jars = @(Get-ChildItem $Mods -Filter 'gtcalcboard-*.jar')
    if ($jars.Count -ne 1) { throw "Expected one calculator mod in the mods folder but found $($jars.Count)." }
    $jars[0]
}
