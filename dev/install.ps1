# Puts our calculator mod into Monifactory. Use -Original to go back to the author's version.
param([switch]$Original)
. (Join-Path $PSScriptRoot 'common.ps1')

if (Get-RunningGame) { Write-Host 'Monifactory is running. Close it, then run this again.'; exit 1 }
$backup = Join-Path $Game 'gtcalcboard-original'

if ($Original) {
    $source = Get-ChildItem $backup -Filter 'gtcalcboard-*.jar' -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $source) { Write-Host 'There is no saved original to go back to.'; exit 1 }
    $source = $source.FullName
} else {
    $source = Build-Mod
}

foreach ($old in @(Get-ChildItem $Mods -Filter 'gtcalcboard-*.jar')) {
    if ($old.Name -like '*-ours.*') {
        Remove-Item $old.FullName
    } else {
        New-Item -ItemType Directory -Force $backup | Out-Null
        Move-Item $old.FullName (Join-Path $backup $old.Name) -Force
    }
}
Copy-Item $source $Mods
Clear-LiveText
Write-Host "Installed $(Split-Path $source -Leaf). Start Monifactory to use it."
