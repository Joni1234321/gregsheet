# The resource pack Greg Pictures. With -Draw: draws its zip again from pack.py, in this work folder, to commit with it.
# Without: puts the zip into the game, as the folder resourcepacks\Greg Pictures. The game keeps a zip open but not a folder, so this works while it runs; F3+T shows it.
param([switch]$Draw)
$ErrorActionPreference = 'Stop'
# Not from common.ps1, which stops in a work folder because the Java kit is not there.
$Game = if ($env:MONIFACTORY_DIR) { $env:MONIFACTORY_DIR.TrimEnd('\') } else { Join-Path $env:USERPROFILE 'curseforge\minecraft\Instances\Monifactory' }

$source = Join-Path (Split-Path $PSScriptRoot) 'resourcepack'
if ($Draw) {
    $jar = { param($name) (Get-ChildItem (Join-Path $Game 'mods') -Filter $name | Select-Object -First 1).FullName }
    & python (Join-Path $source 'pack.py') $source (& $jar 'gtceu-*.jar') (Join-Path $Game 'kubejs\assets') (& $jar 'monilabs-*.jar')
    exit $LASTEXITCODE
}

$pack = Join-Path $Game 'resourcepacks\Greg Pictures'
$fresh = Join-Path ([IO.Path]::GetTempPath()) "greg-pictures-$PID"
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::ExtractToDirectory((Join-Path $source 'Greg Pictures.zip'), $fresh)
# Also takes out what is no longer in the zip.
robocopy $fresh $pack /MIR /NJH /NJS /NDL /NFL /NP | Out-Null
$failed = $LASTEXITCODE -ge 8
Remove-Item $fresh -Recurse -Force
if ($failed) { throw "Could not write to $pack" }
Write-Host "Greg Pictures is updated: $((Get-ChildItem $pack -Recurse -File).Count) files. In the game, press F3+T."
$options = Join-Path $Game 'options.txt'
if (-not (Select-String -Path $options -SimpleMatch '"file/Greg Pictures"' -Quiet)) { Write-Host "Switch on 'Greg Pictures' once in the game, under Options > Resource Packs." }
