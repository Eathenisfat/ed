# Tether host: sends this PC's screen to the relay and carries out phone commands.
# Runs with Windows PowerShell 5.1, which is already on Windows 11. Nothing to install.
# Stop it by closing its window or signing out.

$ErrorActionPreference = "Stop"

# Problems go to tether-host.log next to this script, since the window is usually hidden.
# The log is cleared when it passes 50 KB so it can't fill the disk.
$logPath = Join-Path $PSScriptRoot "tether-host.log"
$lastLogged = ""
function Write-Log([string]$message) {
    if ($message -eq $script:lastLogged) { return }
    $script:lastLogged = $message
    Write-Host $message
    try {
        if ((Test-Path $logPath) -and (Get-Item $logPath).Length -gt 50KB) { Clear-Content $logPath }
        Add-Content -Path $logPath -Value ((Get-Date -Format "yyyy-MM-dd HH:mm:ss") + "  " + $message)
    } catch { }
}
trap {
    Write-Log ("Tether stopped: " + $_.Exception.Message)
    break
}

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
Add-Type -Namespace Tether -Name Native -MemberDefinition @"
[DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
[DllImport("user32.dll")] public static extern void mouse_event(uint flags, uint dx, uint dy, int data, UIntPtr extra);
[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags);
"@

$config = Get-Content -Raw -Path (Join-Path $PSScriptRoot "config.json") | ConvertFrom-Json
$relay = $config.relayUrl.TrimEnd("/")
$headers = @{ "x-token" = $config.token }
$maxWidth = if ($config.maxWidth) { [int]$config.maxWidth } else { 1280 }
$frameMs = if ($config.frameMs) { [int]$config.frameMs } else { 500 }

# Keep the PC awake and the screen on while this runs.
# ES_CONTINUOUS | ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED = 0x80000003.
# Written in decimal because PowerShell reads 0x80000003 as a negative number, which Windows rejects.
[Tether.Native]::SetThreadExecutionState([uint32]2147483651) | Out-Null

$jpegEncoder = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq "image/jpeg" }

function Get-ScreenJpeg {
    $bounds = [System.Windows.Forms.SystemInformation]::VirtualScreen
    $shot = New-Object System.Drawing.Bitmap $bounds.Width, $bounds.Height
    $grab = [System.Drawing.Graphics]::FromImage($shot)
    $grab.CopyFromScreen($bounds.Left, $bounds.Top, 0, 0, $shot.Size)
    $grab.Dispose()

    $out = $shot
    if ($shot.Width -gt $maxWidth) {
        $newHeight = [int]($shot.Height * $maxWidth / $shot.Width)
        $out = New-Object System.Drawing.Bitmap $maxWidth, $newHeight
        $draw = [System.Drawing.Graphics]::FromImage($out)
        $draw.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $draw.DrawImage($shot, 0, 0, $maxWidth, $newHeight)
        $draw.Dispose()
    }

    $quality = New-Object System.Drawing.Imaging.EncoderParameters 1
    $quality.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter -ArgumentList ([System.Drawing.Imaging.Encoder]::Quality), ([long]45)
    $stream = New-Object System.IO.MemoryStream
    $out.Save($stream, $jpegEncoder, $quality)
    if ($out -ne $shot) { $out.Dispose() }
    $shot.Dispose()
    # The comma stops PowerShell from unrolling the bytes into a list of numbers.
    return ,$stream.ToArray()
}

function Get-SendKeysText([string]$text) {
    # SendKeys treats these characters as commands, so wrap each one in braces.
    return ($text -replace '([+^%~(){}\[\]])', '{$1}')
}

function Move-And-Click($cmd) {
    $bounds = [System.Windows.Forms.SystemInformation]::VirtualScreen
    $px = [int]($bounds.Left + $cmd.x * ($bounds.Width - 1))
    $py = [int]($bounds.Top + $cmd.y * ($bounds.Height - 1))
    [Tether.Native]::SetCursorPos($px, $py) | Out-Null
    if ($cmd.button -eq "right") {
        [Tether.Native]::mouse_event(0x0008, 0, 0, 0, [UIntPtr]::Zero)
        [Tether.Native]::mouse_event(0x0010, 0, 0, 0, [UIntPtr]::Zero)
    } else {
        [Tether.Native]::mouse_event(0x0002, 0, 0, 0, [UIntPtr]::Zero)
        [Tether.Native]::mouse_event(0x0004, 0, 0, 0, [UIntPtr]::Zero)
    }
}

$keyMap = @{
    enter     = "{ENTER}"
    backspace = "{BACKSPACE}"
    tab       = "{TAB}"
    escape    = "{ESC}"
    copy      = "^c"
    paste     = "^v"
    undo      = "^z"
    alttab    = "%{TAB}"
}

function Invoke-PhoneCommand($cmd) {
    switch ($cmd.type) {
        "click"  { Move-And-Click $cmd }
        "scroll" { [Tether.Native]::mouse_event(0x0800, 0, 0, [int]($cmd.notches * 120), [UIntPtr]::Zero) }
        "key"    { [System.Windows.Forms.SendKeys]::SendWait($keyMap[$cmd.key]) }
        "text"   { [System.Windows.Forms.SendKeys]::SendWait((Get-SendKeysText $cmd.text)) }
    }
}

Write-Log "Tether started. Sending the screen to $relay"

while ($true) {
    try {
        [byte[]]$jpeg = Get-ScreenJpeg
        Invoke-WebRequest -Uri "$relay/host/frame" -Method Post -Headers $headers -Body $jpeg -ContentType "image/jpeg" -UseBasicParsing | Out-Null

        $commands = Invoke-RestMethod -Uri "$relay/host/commands" -Headers $headers -UseBasicParsing
        foreach ($cmd in @($commands)) {
            Invoke-PhoneCommand $cmd
        }
    } catch {
        Write-Log ("Problem: " + $_.Exception.Message.TrimEnd(".") + ". Trying again in 5 seconds.")
        Start-Sleep -Seconds 5
        continue
    }
    Start-Sleep -Milliseconds $frameMs
}
