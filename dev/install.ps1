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
    # The mod's id was gtcalcboard until 2026-12-21. Boards, notes and settings from before are copied to the new names once; the old files stay.
    foreach ($folder in @($Game) + @(Get-ChildItem (Join-Path $Game 'saves') -Directory | ForEach-Object FullName)) {
        $to = Join-Path $folder 'gregsheet'
        if ((Test-Path $to) -or -not (Test-Path (Join-Path $folder 'gtcalcboard'))) { continue }
        Copy-Item (Join-Path $folder 'gtcalcboard') $to -Recurse
        if (Test-Path (Join-Path $to 'calcboard_save.nbt')) { Rename-Item (Join-Path $to 'calcboard_save.nbt') 'gregsheet_save.nbt' }
        Write-Host "Copied $folder\gtcalcboard to $to."
    }
    foreach ($end in '-client.toml', '_filters.json') {
        $from = Join-Path $Game "config\gtcalcboard$end"
        $to = Join-Path $Game "config\gregsheet$end"
        if ((Test-Path $from) -and -not (Test-Path $to)) { Copy-Item $from $to }
    }
    # The key bindings, and the text pack that is switched on.
    $options = Join-Path $Game 'options.txt'
    $before = [IO.File]::ReadAllText($options)
    $after = $before.Replace('key.gtcalcboard.', 'key.gregsheet.').Replace('Calcboard live text', $TextPackName)
    if ($after -cne $before) { [IO.File]::WriteAllText($options, $after) }
    $oldPack = Join-Path $Game 'resourcepacks\Calcboard live text'
    if (Test-Path $oldPack) {
        Remove-Item $oldPack -Recurse -Force
        Write-LiveText
    }
}

foreach ($old in @(Get-ChildItem $Mods | Where-Object Name -match '^(gregsheet|gtcalcboard)-.*\.jar$')) {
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
