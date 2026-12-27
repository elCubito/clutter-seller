# Puts an icon that starts the application on the desktop.
$ErrorActionPreference = "Stop"
$shortcut = (New-Object -ComObject WScript.Shell).CreateShortcut(
    (Join-Path ([Environment]::GetFolderPath("Desktop")) "Clutter Seller.lnk"))
$shortcut.TargetPath = "powershell.exe"
$shortcut.Arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$PSScriptRoot\start.ps1`""
$shortcut.WorkingDirectory = Split-Path (Split-Path $PSScriptRoot)
$shortcut.IconLocation = "$PSScriptRoot\clutter-seller.ico"
$shortcut.Save()
Write-Host "Ikona jest na pulpicie."
