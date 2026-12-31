<#
.SYNOPSIS
    Fast offline Kotlin/Java build script for Command Deck.
.DESCRIPTION
    Compiles all .kt (and optional .java) sources in src/ targeting JVM 17 and Kotlin 2.1
    (matching LazyLib 3.0.0 Kotlin-Runtime.jar) and atomically writes jars/CommandDeck.jar
    so hot-reload agents never read a partial jar.
.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File build.ps1 -Clean
#>
param(
    [switch]$Clean,
    [string]$GameRoot = '',
    [string]$KotlincPath = '',
    [string]$JdkBin = ''
)

$ErrorActionPreference = 'Stop'
$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()

function Fail([string]$Message) {
    [Console]::Error.WriteLine("BUILD_FAILED: $Message")
    exit 1
}

$ProjectRoot = $PSScriptRoot
$ModsRoot = Split-Path -Parent $ProjectRoot
if (-not $GameRoot) {
    $GameRoot = Split-Path -Parent $ModsRoot
}
$CoreDir = Join-Path $GameRoot 'starsector-core'
$SrcDir = Join-Path $ProjectRoot 'src'
$BuildDir = Join-Path $ProjectRoot 'build'
$ClassesDir = Join-Path $BuildDir 'classes'
$JarsDir = Join-Path $ProjectRoot 'jars'
$OutputJar = Join-Path $JarsDir 'CommandDeck.jar'
$TempJar = Join-Path $JarsDir 'CommandDeck.jar.tmp'

if ($Clean -and (Test-Path -LiteralPath $BuildDir)) {
    Remove-Item -LiteralPath $BuildDir -Recurse -Force
}

# Locate kotlinc
if (-not $KotlincPath) {
    $cmd = Get-Command kotlinc -ErrorAction SilentlyContinue
    if ($cmd) {
        $KotlincPath = $cmd.Source
    } else {
        $candidates = @(
            (Join-Path $env:LOCALAPPDATA 'Programs\kotlinc\bin\kotlinc.bat'),
            (Join-Path $env:LOCALAPPDATA 'Programs\IntelliJ IDEA Ultimate\plugins\Kotlin\kotlinc\bin\kotlinc.bat'),
            (Join-Path $env:LOCALAPPDATA 'Programs\IntelliJ IDEA Community Edition\plugins\Kotlin\kotlinc\bin\kotlinc.bat')
        )
        foreach ($c in $candidates) {
            if (Test-Path -LiteralPath $c) { $KotlincPath = $c; break }
        }
    }
}
if (-not $KotlincPath -or -not (Test-Path -LiteralPath $KotlincPath)) {
    Fail "kotlinc not found on PATH or standard install directories. Pass -KotlincPath."
}

# Locate jar.exe and javac.exe
if (-not $JdkBin) {
    $jarCmd = Get-Command jar -ErrorAction SilentlyContinue
    if ($jarCmd) {
        $JdkBin = Split-Path -Parent $jarCmd.Source
    } elseif (Test-Path -LiteralPath 'C:\Program Files\Java\jdk-17\bin\jar.exe') {
        $JdkBin = 'C:\Program Files\Java\jdk-17\bin'
    }
}
$JarExe = Join-Path $JdkBin 'jar.exe'
$JavacExe = Join-Path $JdkBin 'javac.exe'
if (-not (Test-Path -LiteralPath $JarExe)) {
    Fail "jar.exe not found in '$JdkBin'. Pass -JdkBin."
}

function Find-ModFolder([string]$ModId) {
    foreach ($dir in Get-ChildItem -LiteralPath $ModsRoot -Directory) {
        $info = Join-Path $dir.FullName 'mod_info.json'
        if (-not (Test-Path -LiteralPath $info)) { continue }
        $raw = Get-Content -Raw -LiteralPath $info
        $stripped = [regex]::Replace($raw, '"dependencies"\s*:\s*\[.*?\]', '', 'Singleline')
        if ($stripped -match ('"id"\s*:\s*"' + [regex]::Escape($ModId) + '"')) {
            return $dir.FullName
        }
    }
    Fail "Required dependency mod '$ModId' not found under $ModsRoot"
}

$LazyLibDir = Find-ModFolder 'lw_lazylib'
$StarUIDir = Find-ModFolder 'staruilib'
$PatchLibDir = Find-ModFolder 'patchlib'

$ClasspathJars = @(
    (Join-Path $CoreDir 'starfarer.api.jar'),
    (Join-Path $CoreDir 'lwjgl.jar'),
    (Join-Path $CoreDir 'lwjgl_util.jar'),
    (Join-Path $CoreDir 'log4j-1.2.9.jar'),
    (Join-Path $CoreDir 'json.jar'),
    (Join-Path $CoreDir 'xstream-1.4.10.jar'),
    (Join-Path $LazyLibDir 'jars\LazyLib.jar'),
    (Join-Path $LazyLibDir 'jars\LazyLib-Kotlin.jar'),
    (Join-Path $LazyLibDir 'jars\internal\Kotlin-Runtime.jar'),
    (Join-Path $StarUIDir 'jars\StarUILib.jar'),
    (Join-Path $PatchLibDir 'jars\PatchLibAPI.jar')
)

foreach ($jarPath in $ClasspathJars) {
    if (-not (Test-Path -LiteralPath $jarPath)) {
        Fail "Missing compile dependency jar: $jarPath"
    }
}

if (-not (Test-Path -LiteralPath $SrcDir)) {
    Fail "Source directory not found: $SrcDir"
}

$ktFiles = @(Get-ChildItem -LiteralPath $SrcDir -Recurse -Filter '*.kt' -File | Sort-Object FullName | ForEach-Object { $_.FullName })
$javaFiles = @(Get-ChildItem -LiteralPath $SrcDir -Recurse -Filter '*.java' -File | Sort-Object FullName | ForEach-Object { $_.FullName })
if ($ktFiles.Count -eq 0 -and $javaFiles.Count -eq 0) {
    Fail "No .kt or .java source files found under $SrcDir"
}

if (Test-Path -LiteralPath $ClassesDir) {
    Remove-Item -LiteralPath $ClassesDir -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $ClassesDir, $JarsDir | Out-Null

$classpath = $ClasspathJars -join ';'

if ($ktFiles.Count -gt 0) {
    $argFile = Join-Path $BuildDir 'kotlinc.args'
    # Always pass -no-stdlib -no-reflect and compile strictly against LazyLib 3.0's Kotlin-Runtime.jar (2.1.20)
    # so no newer stdlib APIs can be resolved. kotlinc 2.5+ requires api/language version >= 2.2; older 2.1-2.4 use 2.1.
    $ktHome = Split-Path -Parent (Split-Path -Parent $KotlincPath)
    $buildTxt = Join-Path $ktHome 'build.txt'
    $ktVerStr = ''
    if (Test-Path -LiteralPath $buildTxt) {
        $ktVerStr = (Get-Content -Raw -LiteralPath $buildTxt).Trim()
    } else {
        $prevEap = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try { $ktVerStr = ((& $KotlincPath -version 2>&1) -join ' ') } finally { $ErrorActionPreference = $prevEap }
    }
    $ktCompatVer = '2.1'
    if ($ktVerStr -match '(\d+)\.(\d+)') {
        $maj = [int]$Matches[1]
        $min = [int]$Matches[2]
        if ($maj -gt 2 -or ($maj -eq 2 -and $min -ge 5)) {
            $ktCompatVer = '2.2'
        }
    }
    $ktArgs = @(
        '-no-stdlib',
        '-no-reflect',
        '-jvm-target', '17',
        '-api-version', $ktCompatVer,
        '-language-version', $ktCompatVer,
        '-module-name', 'CommandDeck',
        '-cp', $classpath,
        '-d', $ClassesDir
    ) + $ktFiles + $javaFiles

    $argLines = $ktArgs | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }
    [System.IO.File]::WriteAllLines($argFile, [string[]]$argLines, [System.Text.UTF8Encoding]::new($false))

    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $KotlincPath "@$argFile"
        $ktExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEap
    }
    if ($ktExit -ne 0) {
        Fail "kotlinc compilation failed (exit code $ktExit)"
    }
}

if ($javaFiles.Count -gt 0) {
    if (-not (Test-Path -LiteralPath $JavacExe)) {
        Fail "javac.exe not found in '$JdkBin' (needed for .java sources)"
    }
    $javaCp = "$ClassesDir;$classpath"
    & $JavacExe --release 17 -encoding UTF-8 -cp $javaCp -d $ClassesDir @javaFiles
    if ($LASTEXITCODE -ne 0) {
        Fail "javac compilation failed (exit code $LASTEXITCODE)"
    }
}

if (Test-Path -LiteralPath $TempJar) {
    Remove-Item -LiteralPath $TempJar -Force
}
& $JarExe --create --file $TempJar -C $ClassesDir .
if ($LASTEXITCODE -ne 0) {
    Fail "jar packaging failed (exit code $LASTEXITCODE)"
}

Move-Item -LiteralPath $TempJar -Destination $OutputJar -Force

$classCount = (Get-ChildItem -LiteralPath $ClassesDir -Recurse -Filter '*.class' -File).Count
$jarSizeKb = [math]::Round((Get-Item -LiteralPath $OutputJar).Length / 1KB, 1)
$stopwatch.Stop()
Write-Host ("BUILD_OK: {0} ({1} classes, {2} KB) from {3} .kt + {4} .java files in {5:N2}s" -f $OutputJar, $classCount, $jarSizeKb, $ktFiles.Count, $javaFiles.Count, $stopwatch.Elapsed.TotalSeconds)
