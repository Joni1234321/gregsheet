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
    $jar = Join-Path $Root "build\libs\gregsheet-1.20.1-$version.jar"
    if (-not (Test-Path $jar)) { throw "The build finished but $jar is missing." }
    $jar
}

# HotPush reads class files with the copy of ASM inside Java.
$ReadClasses = 'asm', 'asm.tree' | ForEach-Object { "--add-exports=java.base/jdk.internal.org.objectweb.$_=ALL-UNNAMED" }

# Builds the tool that goes into the running game (dev/hotpush). Returns the agent jar and the folder of the starter class.
# The agent jar is named after its sources: a game that loaded one keeps it open, and a changed agent needs a new file.
function Get-PushAgent {
    $state = Join-Path $Root '.tools\hotpush'
    New-Item -ItemType Directory -Force $state | Out-Null
    $hashes = (Get-ChildItem (Join-Path $PSScriptRoot 'hotpush') -File | Sort-Object Name | Get-FileHash).Hash -join ''
    $hash = (Get-FileHash -InputStream ([IO.MemoryStream]::new([Text.Encoding]::ASCII.GetBytes($hashes)))).Hash.Substring(0, 12)
    $classes = Join-Path $state 'classes'
    $agent = Join-Path $state "agent-$hash.jar"
    & "$Java\bin\javac.exe" $ReadClasses -d $classes (Join-Path $PSScriptRoot 'hotpush\HotPush.java') (Join-Path $PSScriptRoot 'hotpush\HotPushAgent.java')
    if ($LASTEXITCODE -ne 0) { throw 'Could not build the push tool.' }
    if (-not (Test-Path $agent)) {
        & "$Java\bin\jar.exe" cfm $agent (Join-Path $PSScriptRoot 'hotpush\manifest.txt') -C $classes .
        if ($LASTEXITCODE -ne 0) { throw 'Could not package the push tool.' }
        Get-ChildItem $state -Filter 'agent*.jar' | Where-Object FullName -ne $agent | Remove-Item -ErrorAction SilentlyContinue
    }
    $agent, $classes
}

# The game loads this jar at startup (-javaagent, see dev/LIVE_UPDATES.md), so it must never move, and it is only built when missing:
# the game keeps it open while it runs.
$StartupAgent = Join-Path $Root '.tools\hotpush\startup.jar'
if (-not (Test-Path $StartupAgent)) {
    $startupClasses = Join-Path $Root '.tools\hotpush\startup-classes'
    & "$Java\bin\javac.exe" -d $startupClasses (Join-Path $PSScriptRoot 'hotpush\HotPushStartup.java')
    if ($LASTEXITCODE -ne 0) { throw 'Could not build the startup helper.' }
    & "$Java\bin\jar.exe" cfm $StartupAgent (Join-Path $PSScriptRoot 'hotpush\startup-manifest.txt') -C $startupClasses .
    if ($LASTEXITCODE -ne 0) { throw 'Could not package the startup helper.' }
}

function Get-InstalledJar {
    $jars = @(Get-ChildItem $Mods -Filter 'gregsheet-*.jar')
    if ($jars.Count -ne 1) { throw "Expected one Gregsheet file in the mods folder but found $($jars.Count). Close the game and run install.ps1." }
    $jars[0]
}

# Button text, web pages and our notes reach a running game through a resource pack, because the game keeps the mod file open.
$TextPackName = 'Gregsheet live text'
$TextPack = Join-Path $Game "resourcepacks\$TextPackName"
$TextPackLang = Join-Path $TextPack 'assets\gregsheet\lang'
$TextPackWeb = Join-Path $TextPack 'assets\gregsheet\web'
$TextPackNotes = Join-Path $TextPack 'assets\gregsheet\gregsheet_notes'

# Puts the button text, web pages and notes of this mod jar into the pack.
function Write-LiveText($Jar) {
    New-Item -ItemType Directory -Force $TextPackLang | Out-Null
    # 15 is the pack format of Minecraft 1.20.1.
    $about = '{"pack":{"pack_format":15,"description":"Button text and web pages sent by dev/push.ps1. Safe to leave on."}}'
    [IO.File]::WriteAllText((Join-Path $TextPack 'pack.mcmeta'), $about)
    foreach ($old in $TextPackWeb, $TextPackNotes) { if (Test-Path $old) { Remove-Item $old -Recurse -Force } }
    Push-Location $TextPack
    & "$Java\bin\jar.exe" xf $Jar assets/gregsheet/lang assets/gregsheet/web assets/gregsheet/gregsheet_notes
    Pop-Location
}

# The pack wins over the mod's own files, so its copies must go when a new mod file is installed.
# The lang files stay, empty, so the pack keeps its namespace and does not have to be switched on again.
function Clear-LiveText {
    if (Test-Path $TextPackWeb) { Remove-Item $TextPackWeb -Recurse -Force }
    if (Test-Path $TextPackNotes) { Remove-Item $TextPackNotes -Recurse -Force }
    if (-not (Test-Path $TextPackLang)) { return }
    Get-ChildItem $TextPackLang -Filter '*.json' | ForEach-Object { [IO.File]::WriteAllText($_.FullName, '{}') }
}

function Test-LiveTextOn {
    $options = Join-Path $Game 'options.txt'
    (Test-Path $options) -and [bool](Select-String -Path $options -Pattern "^resourcePacks:.*$([regex]::Escape($TextPackName))")
}
