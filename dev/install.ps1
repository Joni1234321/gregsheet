# Puts Gregsheet into Monifactory. Use -Original to go back to the mod it started from.
param([switch]$Original)
. (Join-Path $PSScriptRoot 'common.ps1')

if (Get-RunningGame) { Write-Host 'Monifactory is running. Close it, then run this again.'; exit 1 }
$backup = Join-Path $Game 'before-gregsheet\original-mod'

if ($Original) {
    $source = Get-ChildItem $backup -Filter '*.jar' -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $source) { Write-Host 'There is no saved original to go back to.'; exit 1 }
    $source = $source.FullName
} else {
    $source = Build-Mod
}

# Never both: the original goes out when ours comes in, and the other way round.
Get-ChildItem $Mods -Filter 'gregsheet-*.jar' | Remove-Item
Get-ChildItem $backup -Filter '*.jar' -ErrorAction SilentlyContinue | ForEach-Object { Join-Path $Mods $_.Name } | Where-Object { Test-Path $_ } | Remove-Item
Copy-Item $source $Mods
Clear-LiveText
Write-Host "Installed $(Split-Path $source -Leaf). Start Monifactory to use it."
