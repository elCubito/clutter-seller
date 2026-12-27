# Starts the application on this computer and opens it in the browser. Closing the window stops it.
$ErrorActionPreference = "Stop"
$root = Split-Path (Split-Path $PSScriptRoot)
$address = "http://localhost:8080"
Set-Location $root
$Host.UI.RawUI.WindowTitle = "Clutter Seller"

function Test-App {
    try {
        (Invoke-WebRequest "$address/actuator/health" -UseBasicParsing -TimeoutSec 2).StatusCode -eq 200
    } catch { $false }
}

function Test-Docker {
    # Windows PowerShell treats anything that a program writes to stderr as an error.
    $ErrorActionPreference = "SilentlyContinue"
    docker info *> $null
    $LASTEXITCODE -eq 0
}

function Get-JavaVersion($jdk) {
    $release = Join-Path $jdk "release"
    if ((Test-Path (Join-Path $jdk "bin\javac.exe")) -and (Test-Path $release) -and
        ((Get-Content $release -Raw) -match 'JAVA_VERSION="(\d+)')) { [int]$Matches[1] } else { 0 }
}

# IntelliJ and some installers do not tell Windows where they put Java.
function Find-Java {
    $candidates = @($env:JAVA_HOME)
    $onPath = Get-Command javac.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($onPath) { $candidates += Split-Path (Split-Path $onPath.Source) }
    $folders = "$env:USERPROFILE\.jdks", "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Microsoft"
    $candidates += Get-ChildItem $folders -Directory -ErrorAction SilentlyContinue |
        Sort-Object { Get-JavaVersion $_.FullName } -Descending | ForEach-Object FullName
    $candidates | Where-Object { $_ -and (Get-JavaVersion $_) -ge 25 } | Select-Object -First 1
}

try {
    if (Test-App) {
        Start-Process $address
        exit
    }
    if (-not (Test-Path .env)) {
        throw "Brakuje pliku .env z hasłem. Zrób go z .env.example według README."
    }
    $java = Find-Java
    if (-not $java) { throw "Nie znaleziono Javy (JDK 25 lub nowszej). Zainstaluj ją, np. poleceniem: winget install EclipseAdoptium.Temurin.25.JDK" }
    $env:JAVA_HOME = $java
    if (-not (Test-Docker)) {
        Write-Host "Uruchamiam Docker Desktop..."
        $docker = Join-Path $env:ProgramFiles "Docker\Docker\Docker Desktop.exe"
        if (-not (Test-Path $docker)) { throw "Nie znaleziono Docker Desktop." }
        Start-Process $docker
        $deadline = (Get-Date).AddMinutes(3)
        while (-not (Test-Docker)) {
            if ((Get-Date) -gt $deadline) { throw "Docker Desktop nie uruchomił się w ciągu 3 minut." }
            Start-Sleep 3
        }
    }

    # The web part takes the longest to build, so only after an update.
    $version = [string](git rev-parse HEAD)
    $marker = "target\started-version"
    $options = @()
    if ((Test-Path $marker) -and (Test-Path target\classes\static\index.html) -and ((Get-Content $marker) -eq $version)) {
        $options = "-Dskip.npm", "-Dskip.installnodenpm"
    } else {
        Write-Host "Przygotowuję nową wersję, to potrwa około minuty..."
    }
    Write-Host "Uruchamiam aplikację. Nie zamykaj tego okna, dopóki z niej korzystasz."
    $app = Start-Process .\mvnw.cmd -ArgumentList (@("-q", "spring-boot:run") + $options) -NoNewWindow -PassThru
    # Without this the exit code is not available later.
    $null = $app.Handle
    while (-not (Test-App)) {
        if ($app.HasExited) { throw "Aplikacja nie wystartowała. Przyczyna jest w komunikatach powyżej." }
        Start-Sleep 1
    }
    Set-Content $marker $version
    Start-Process $address
    Write-Host "Aplikacja działa: $address"
    $app.WaitForExit()
} catch {
    Write-Host ""
    Write-Host $_.Exception.Message -ForegroundColor Red
    Read-Host "Naciśnij Enter, aby zamknąć"
    exit 1
}
