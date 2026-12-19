# Started hidden by push.ps1. Waits for the game to close, then puts the version it was running into the mods folder.
param([int]$GameId, [string]$Running, [string]$GameDir)
$env:MONIFACTORY_DIR = $GameDir
. (Join-Path $PSScriptRoot 'common.ps1')
$log = Join-Path $Root '.tools\hotpush\install-on-exit.log'

try {
    Wait-Process -Id $GameId -ErrorAction SilentlyContinue
    if (-not (Test-Path $Running)) { return }
    $installed = Get-InstalledJar
    # Windows can hold the mod file for a moment after the game is gone.
    for ($try = 1; ; $try++) {
        try { Copy-Item $Running $installed.FullName -Force; break }
        catch { if ($try -ge 20) { throw }; Start-Sleep -Seconds 1 }
    }
    Clear-LiveText
    Remove-Item $Running
    Add-Content $log "$(Get-Date -Format s) Installed what game $GameId was running into $($installed.Name)."
} catch {
    Add-Content $log "$(Get-Date -Format s) Could not install after game $GameId closed: $_"
}
