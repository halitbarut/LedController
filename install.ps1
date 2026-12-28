# LedController server installer for Windows 10/11.
#   Install or update:  powershell -ExecutionPolicy Bypass -File install.ps1
#   Remove:             powershell -ExecutionPolicy Bypass -File install.ps1 -Uninstall
# This file is ASCII only (Turkish letters are escaped) because Windows PowerShell 5 misreads UTF-8 files.
param([switch]$Uninstall, [switch]$Purge)

& {
    $ErrorActionPreference = 'Stop'
    $ProgressPreference = 'SilentlyContinue'
    $repository = 'halitbarut/LedController'
    # Holds only the server, not the Android app.
    $package = if ($env:LEDCONTROLLER_PACKAGE) { $env:LEDCONTROLLER_PACKAGE }
        else { "https://github.com/$repository/releases/latest/download/ledcontroller-server.tar.gz" }
    $root = Join-Path $env:LOCALAPPDATA 'LedController'
    $venv = Join-Path $root 'venv'
    $data = Join-Path $root 'data'
    $runKey = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Run'
    $turkish = (Get-UICulture).Name -like 'tr*'

    function Say([string]$English, [string]$Turkish) {
        $message = if ($turkish) { [regex]::Unescape($Turkish) } else { $English }
        Write-Host "`n$message" -ForegroundColor Cyan
    }
    function Stop-Server {
        Get-CimInstance Win32_Process -Filter "Name = 'pythonw.exe'" |
            Where-Object { $_.CommandLine -like "*$venv*" } |
            ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
        Start-Sleep -Seconds 1
    }
    function Invoke-Checked([string]$Program, [string[]]$Arguments) {
        & $Program @Arguments
        if ($LASTEXITCODE -ne 0) { throw "$Program failed with exit code $LASTEXITCODE" }
    }
    function Find-Python {
        foreach ($candidate in @(@('py', '-3'), @('python'), @('python3'))) {
            $program = $candidate[0]
            $prefix = @($candidate | Select-Object -Skip 1)
            if (-not (Get-Command $program -ErrorAction SilentlyContinue)) { continue }
            try {
                $path = & $program @prefix -c 'import sys; print(sys.executable if sys.version_info >= (3, 10) else str())' 2>$null
            } catch { continue }
            if ($LASTEXITCODE -eq 0 -and $path) { return $path }
        }
    }

    if ($Uninstall) {
        # Close the public address, if there is one.
        $installed = Join-Path $root 'bin\ledcontroller.cmd'
        if (Test-Path $installed) { & $installed public off | Out-Null }
        Stop-Server
        Remove-ItemProperty -Path $runKey -Name 'LedController' -ErrorAction SilentlyContinue
        Remove-Item $venv, (Join-Path $root 'bin') -Recurse -Force -ErrorAction SilentlyContinue
        if ($Purge) { Remove-Item $root -Recurse -Force -ErrorAction SilentlyContinue }
        Say 'LedController was removed. Without -Purge, your settings are kept.' `
            'LedController kald\u0131r\u0131ld\u0131. -Purge kullanmad\u0131ysan ayarlar\u0131n duruyor.'
        return
    }

    $python = Find-Python
    if (-not $python) {
        Say 'Installing Python...' 'Python kuruluyor...'
        if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
            throw 'Python 3.10+ is required: https://www.python.org/downloads/'
        }
        Invoke-Checked 'winget' @('install', '--id', 'Python.Python.3.13', '--exact', '--scope', 'user',
            '--accept-package-agreements', '--accept-source-agreements')
        $env:Path = [Environment]::GetEnvironmentVariable('Path', 'User') + ';' + $env:Path
        $python = Find-Python
        if (-not $python) { throw 'Python was installed. Open a new terminal and run this script again.' }
    }

    $temporary = Join-Path ([IO.Path]::GetTempPath()) ([Guid]::NewGuid())
    New-Item $temporary, $root, (Join-Path $root 'bin') -ItemType Directory -Force | Out-Null
    try {
        if ($PSScriptRoot -and (Test-Path (Join-Path $PSScriptRoot 'server\pyproject.toml'))) {
            $source = Join-Path $PSScriptRoot 'server'
        } else {
            Say 'Downloading the server...' 'Sunucu indiriliyor...'
            $archive = Join-Path $temporary 'server.tar.gz'
            Invoke-WebRequest $package -OutFile $archive -UseBasicParsing
            Invoke-Checked "$env:SystemRoot\System32\tar.exe" @('-xzf', $archive, '-C', $temporary)
            $source = Join-Path $temporary 'server'
        }
        Say 'Installing the server...' 'Sunucu kuruluyor...'
        Stop-Server
        Invoke-Checked $python @('-m', 'venv', '--clear', $venv)
        Invoke-Checked (Join-Path $venv 'Scripts\python.exe') @('-m', 'pip', 'install', '--quiet',
            '--disable-pip-version-check', $source)
    } finally {
        Remove-Item $temporary -Recurse -Force -ErrorAction SilentlyContinue
    }

    # Make the `ledcontroller` command available in new terminals.
    $bin = Join-Path $root 'bin'
    $language = if ($turkish) { 'tr' } else { 'en' }
    Set-Content (Join-Path $bin 'ledcontroller.cmd') -Encoding Ascii -Value @(
        '@echo off', 'setlocal', 'chcp 65001 >nul',
        "if not defined LEDCONTROLLER_LANG set LEDCONTROLLER_LANG=$language",
        '"%~dp0..\venv\Scripts\python.exe" -m ledcontroller %*')
    $userPath = [Environment]::GetEnvironmentVariable('Path', 'User')
    if (($userPath -split ';') -notcontains $bin) {
        [Environment]::SetEnvironmentVariable('Path', "$userPath;$bin".TrimStart(';'), 'User')
    }
    $command = Join-Path $bin 'ledcontroller.cmd'

    if (-not (Test-Path (Join-Path $data 'config.json'))) { & $command setup }

    # Bluetooth needs a signed-in user on Windows, so the server starts at sign-in and not as a service.
    $server = Join-Path $venv 'Scripts\pythonw.exe'
    if (-not (Test-Path $runKey)) { New-Item $runKey -Force | Out-Null }
    Set-ItemProperty -Path $runKey -Name 'LedController' -Value "`"$server`" -m ledcontroller serve"
    Start-Process $server -ArgumentList '-m', 'ledcontroller', 'serve' -WindowStyle Hidden

    if (-not (Get-NetFirewallRule -DisplayName 'LedController' -ErrorAction SilentlyContinue)) {
        Say 'Windows will ask for permission so that your phone can reach the server.' `
            'Telefonunun sunucuya ula\u015fabilmesi i\u00e7in Windows izin isteyecek.'
        $rule = "New-NetFirewallRule -DisplayName LedController -Direction Inbound -Protocol TCP -LocalPort 18331 -Action Allow -Profile Private"
        try { Start-Process powershell -Verb RunAs -Wait -WindowStyle Hidden -ArgumentList '-NoProfile', '-Command', $rule }
        catch { Say 'Permission was not given; the phone may not reach the server.' `
                    '\u0130zin verilmedi; telefon sunucuya ula\u015famayabilir.' }
    }

    Start-Sleep -Seconds 2
    if (-not (Get-NetTCPConnection -LocalPort 18331 -State Listen -ErrorAction SilentlyContinue)) {
        throw 'The server did not start. Run "ledcontroller serve" in a new terminal to see why.'
    }
    Say 'The server is running and will start when you sign in.' `
        'Sunucu \u00e7al\u0131\u015f\u0131yor ve oturum a\u00e7t\u0131\u011f\u0131nda kendili\u011finden ba\u015flayacak.'
    if (-not (Test-Path (Join-Path $data 'phones.json'))) { & $command pair }
    Say 'Pair another phone at any time with: ledcontroller pair' `
        '\u0130stedi\u011fin zaman yeni telefon e\u015fle\u015ftirmek i\u00e7in: ledcontroller pair'
}
