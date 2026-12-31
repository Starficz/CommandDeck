<#
.SYNOPSIS
    Builds a TEST-ONLY CommandDeck.jar for scripted campaign checks (smoke.sh checks).
.DESCRIPTION
    Compiles CommandDeck/src/ (clean API-only classpath) and native-smoke/live/kotlin/*.kt
    (test harness + all 9 Kotlin test suites) into -OutJar inside the caller's per-slot staging
    directory. Never modifies jars/CommandDeck.jar or build/ in the checkout, so concurrent
    --shards 3 runs never conflict or hit Windows jar locks.

    Pass -VerifyCheckMod to also compile check-mod/src/livecheck/*.java against the produced jar
    (for fast offline compile verification without launching Starsector).
.EXAMPLE
    powershell -NoProfile -ExecutionPolicy Bypass -File native-smoke\live\build-jar.ps1 -OutJar C:\temp\CommandDeck.jar -VerifyCheckMod
#>
param(
    [Parameter(Mandatory)][string]$OutJar,
    [string]$GameRoot = '',
    [string]$JdkBin = '',
    [string]$KotlincPath = '',
    [switch]$VerifyCheckMod
)

$ErrorActionPreference = 'Stop'
$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()

function Fail([string]$Message) {
    [Console]::Error.WriteLine("LIVE_BUILD_FAILED: $Message")
    exit 1
}

$Here = $PSScriptRoot
$ProjectRoot = Split-Path -Parent (Split-Path -Parent $Here)
$ModsRoot = Split-Path -Parent $ProjectRoot
if (-not $GameRoot) {
    $GameRoot = Split-Path -Parent $ModsRoot
}
$CoreDir = Join-Path $GameRoot 'starsector-core'
$SrcDir = Join-Path $ProjectRoot 'src'
$KtTestDir = Join-Path $Here 'kotlin'
$CheckModSrcDir = Join-Path $Here 'check-mod\src\livecheck'

# Locate JDK bin (javac.exe + jar.exe)
if (-not $JdkBin) {
    if ($env:SMOKE_JAVAC_DIR -and (Test-Path -LiteralPath (Join-Path $env:SMOKE_JAVAC_DIR 'javac.exe'))) {
        $JdkBin = $env:SMOKE_JAVAC_DIR
    } else {
        $smokeCfg = Join-Path $env:LOCALAPPDATA 'starsector-smoke\config'
        if (Test-Path -LiteralPath $smokeCfg) {
            foreach ($line in Get-Content -LiteralPath $smokeCfg) {
                if ($line -match '^javac_dir=(.+)$') {
                    $cand = $Matches[1].Trim()
                    if (Test-Path -LiteralPath (Join-Path $cand 'javac.exe')) {
                        $JdkBin = $cand
                        break
                    }
                }
            }
        }
    }
}
if (-not $JdkBin) {
    $javacCmd = Get-Command javac -ErrorAction SilentlyContinue
    if ($javacCmd) {
        $JdkBin = Split-Path -Parent $javacCmd.Source
    } elseif (Test-Path -LiteralPath 'C:\Program Files\Java\jdk-17\bin\javac.exe') {
        $JdkBin = 'C:\Program Files\Java\jdk-17\bin'
    }
}
$JavacExe = Join-Path $JdkBin 'javac.exe'
$JarExe = Join-Path $JdkBin 'jar.exe'
foreach ($f in $JavacExe, $JarExe) {
    if (-not (Test-Path -LiteralPath $f)) { Fail "Missing JDK tool: $f (pass -JdkBin)" }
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
    Fail "kotlinc not found on PATH or standard install directories (pass -KotlincPath)"
}

# Detect kotlinc compatibility version (2.1 for kotlinc 2.1-2.4, 2.2 for kotlinc 2.5+)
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

function Find-ModFolder([string]$ModId, [bool]$Required = $true) {
    foreach ($dir in Get-ChildItem -LiteralPath $ModsRoot -Directory) {
        $info = Join-Path $dir.FullName 'mod_info.json'
        if (-not (Test-Path -LiteralPath $info)) { continue }
        $raw = Get-Content -Raw -LiteralPath $info
        $stripped = [regex]::Replace($raw, '"dependencies"\s*:\s*\[.*?\]', '', 'Singleline')
        if ($stripped -match ('"id"\s*:\s*"' + [regex]::Escape($ModId) + '"')) {
            return $dir.FullName
        }
    }
    if ($Required) { Fail "Required dependency mod '$ModId' not found under $ModsRoot" }
    return $null
}

$LazyLibDir = Find-ModFolder 'lw_lazylib' $true
$StarUIDir = Find-ModFolder 'staruilib' $true
$LunaLibDir = Find-ModFolder 'lunalib' $true
$PatchLibDir = Find-ModFolder 'patchlib' $true
$ConsoleDir = Find-ModFolder 'lw_console' $false

$ApiJars = @(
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
    (Join-Path $LunaLibDir 'jars\LunaLib.jar')
)
foreach ($jarPath in $ApiJars) {
    if (-not (Test-Path -LiteralPath $jarPath)) { Fail "Missing compile jar: $jarPath" }
}

$TestExtraJars = @(
    (Join-Path $CoreDir 'starfarer_obf.jar'),
    (Join-Path $CoreDir 'fs.common_obf.jar'),
    (Join-Path $PatchLibDir 'jars\PatchLibAPI.jar')
)
if ($ConsoleDir) {
    $consoleJar = Join-Path $ConsoleDir 'jars\lw_Console.jar'
    if (Test-Path -LiteralPath $consoleJar) { $TestExtraJars += $consoleJar }
}
foreach ($jarPath in $TestExtraJars) {
    if (-not (Test-Path -LiteralPath $jarPath)) { Fail "Missing test classpath jar: $jarPath" }
}

$OutJar = [IO.Path]::GetFullPath($OutJar)
$OutDir = Split-Path -Parent $OutJar
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$Work = Join-Path $OutDir 'cmddeck-live-work'
if (Test-Path -LiteralPath $Work) { Remove-Item -LiteralPath $Work -Recurse -Force }
$ModClasses = Join-Path $Work 'mod-classes'
$CheckApiClasses = Join-Path $Work 'check-api-classes'
$KtTestClasses = Join-Path $Work 'kt-test-classes'
$JavaVerifyClasses = Join-Path $Work 'java-verify-classes'
$EmptySrc = Join-Path $Work 'empty-src'
New-Item -ItemType Directory -Force -Path $ModClasses, $CheckApiClasses, $KtTestClasses, $EmptySrc | Out-Null

function Invoke-Kotlinc([string]$Label, [string]$ArgFilePath, [string[]]$ArgsList) {
    $argLines = $ArgsList | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' }
    [System.IO.File]::WriteAllLines($ArgFilePath, [string[]]$argLines, [System.Text.UTF8Encoding]::new($false))
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $KotlincPath "@$ArgFilePath"
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevEap
    }
    if ($code -ne 0) { Fail "$Label kotlinc failed (exit code $code)" }
}

try {
    # Pass 1: Compile CommandDeck/src/ cleanly against public API jars only
    $modKtFiles = @(Get-ChildItem -LiteralPath $SrcDir -Recurse -Filter '*.kt' -File | Sort-Object FullName | ForEach-Object { $_.FullName })
    $modJavaFiles = @(Get-ChildItem -LiteralPath $SrcDir -Recurse -Filter '*.java' -File | Sort-Object FullName | ForEach-Object { $_.FullName })
    if ($modKtFiles.Count -eq 0 -and $modJavaFiles.Count -eq 0) {
        Fail "No source files found under $SrcDir"
    }

    $apiCp = $ApiJars -join ';'
    if ($modKtFiles.Count -gt 0) {
        Write-Host "Pass 1: kotlinc CommandDeck src ($($modKtFiles.Count) .kt files)"
        $pass1Args = @(
            '-no-stdlib', '-no-reflect', '-jvm-target', '17',
            '-api-version', $ktCompatVer, '-language-version', $ktCompatVer,
            '-module-name', 'CommandDeck',
            '-cp', $apiCp,
            '-d', $ModClasses
        ) + $modKtFiles + $modJavaFiles
        Invoke-Kotlinc 'Pass 1 (mod src)' (Join-Path $Work 'pass1.args') $pass1Args
    }
    if ($modJavaFiles.Count -gt 0) {
        & $JavacExe --release 17 -nowarn -encoding UTF-8 -proc:none -sourcepath $EmptySrc -implicit:none `
            -cp "$ModClasses;$apiCp" -d $ModClasses @modJavaFiles
        if ($LASTEXITCODE -ne 0) { Fail "Pass 1 javac failed" }
    }

    # Pass 2: Compile check-mod API Java classes (everything except Groups.java and CheckPlugin.java)
    # so Kotlin live tests compile cleanly against livecheck.{Ctx,Step,Colony,Time,Ui,Runner}.
    # These classes are NOT packaged into OutJar; run-live-checks.sh compiles check-mod into live_checks.jar.
    $checkApiJavaFiles = @(Get-ChildItem -LiteralPath $CheckModSrcDir -Filter '*.java' -File |
        Where-Object { $_.Name -notin @('Groups.java', 'CheckPlugin.java', 'Runner.java') } |
        Sort-Object FullName | ForEach-Object { $_.FullName })
    if ($checkApiJavaFiles.Count -eq 0) {
        Fail "No check-mod API Java files found under $CheckModSrcDir"
    }
    $checkApiCp = ($ApiJars + $TestExtraJars) -join ';'
    Write-Host "Pass 2: javac check-mod API ($($checkApiJavaFiles.Count) .java files)"
    & $JavacExe --release 17 -nowarn -encoding UTF-8 -proc:none -sourcepath $EmptySrc -implicit:none `
        -cp $checkApiCp -d $CheckApiClasses @checkApiJavaFiles
    if ($LASTEXITCODE -ne 0) { Fail "Pass 2 javac (check-mod API) failed" }

    # Pass 3: Compile native-smoke/live/kotlin/*.kt against CommandDeck + check-mod API + game/mod jars
    $testKtFiles = @(Get-ChildItem -LiteralPath $KtTestDir -Recurse -Filter '*.kt' -File | Sort-Object FullName | ForEach-Object { $_.FullName })
    if ($testKtFiles.Count -eq 0) {
        Fail "No Kotlin live-check files found under $KtTestDir"
    }
    $testCp = (@($ModClasses, $CheckApiClasses) + $ApiJars + $TestExtraJars) -join ';'
    Write-Host "Pass 3: kotlinc live checks ($($testKtFiles.Count) .kt files)"
    $pass3Args = @(
        '-no-stdlib', '-no-reflect', '-jvm-target', '17',
        '-api-version', $ktCompatVer, '-language-version', $ktCompatVer,
        '-module-name', 'CommandDeckLiveChecks',
        ("-Xfriend-paths=" + ($ModClasses -replace '\\', '/')),
        '-cp', $testCp,
        '-d', $KtTestClasses
    ) + $testKtFiles
    Invoke-Kotlinc 'Pass 3 (live kotlin)' (Join-Path $Work 'pass3.args') $pass3Args

    # Package mod-classes + kt-test-classes into OutJar (never check-api-classes)
    $TempJar = "$OutJar.tmp"
    if (Test-Path -LiteralPath $TempJar) { Remove-Item -LiteralPath $TempJar -Force }
    & $JarExe --create --file $TempJar -C $ModClasses . -C $KtTestClasses .
    if ($LASTEXITCODE -ne 0) { Fail "jar packaging failed" }
    Move-Item -LiteralPath $TempJar -Destination $OutJar -Force

    # Optional Pass 4: verify full check-mod Java compilation (Groups.java, CheckPlugin.java, Runner.java, etc.)
    if ($VerifyCheckMod) {
        New-Item -ItemType Directory -Force -Path $JavaVerifyClasses | Out-Null
        $allCheckJava = @(Get-ChildItem -LiteralPath $CheckModSrcDir -Filter '*.java' -File | Sort-Object FullName | ForEach-Object { $_.FullName })
        $verifyCp = (@($OutJar) + $ApiJars + $TestExtraJars) -join ';'
        Write-Host "Pass 4: javac verify full check-mod ($($allCheckJava.Count) .java files)"
        & $JavacExe --release 17 -nowarn -encoding UTF-8 -proc:none -sourcepath $EmptySrc -implicit:none `
            -cp $verifyCp -d $JavaVerifyClasses @allCheckJava
        if ($LASTEXITCODE -ne 0) { Fail "Pass 4 javac verify check-mod failed" }
    }

    $jarSizeKb = [math]::Round((Get-Item -LiteralPath $OutJar).Length / 1KB, 1)
    $stopwatch.Stop()
    Write-Host ("LIVE_BUILD_OK: {0} ({1} KB) from {2} mod + {3} test .kt files in {4:N2}s" -f $OutJar, $jarSizeKb, $modKtFiles.Count, $testKtFiles.Count, $stopwatch.Elapsed.TotalSeconds)
} finally {
    if (Test-Path -LiteralPath $Work) {
        Remove-Item -LiteralPath $Work -Recurse -Force -ErrorAction SilentlyContinue
    }
}
