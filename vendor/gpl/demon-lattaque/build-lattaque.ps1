# Part of the GPLv3-or-later Demon of Ignorance L'Attaque fork.
param(
    [string]$JdkHome = $env:JAVA_HOME
)

$ErrorActionPreference = "Stop"
$root = [IO.Path]::GetFullPath($PSScriptRoot)
$classes = [IO.Path]::GetFullPath((Join-Path $root "build\lattaque\classes"))
$buildRoot = [IO.Path]::GetFullPath((Join-Path $root "build\lattaque"))
$dist = [IO.Path]::GetFullPath((Join-Path $root "dist"))

if (-not $classes.StartsWith($buildRoot, [StringComparison]::OrdinalIgnoreCase)) {
    throw "Refusing to clean unexpected classes path: $classes"
}
if (Test-Path -LiteralPath $classes) {
    Remove-Item -LiteralPath $classes -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $classes, $dist | Out-Null

if ($JdkHome) {
    $javac = Join-Path $JdkHome "bin\javac.exe"
    $jar = Join-Path $JdkHome "bin\jar.exe"
    if (-not (Test-Path -LiteralPath $javac) -or -not (Test-Path -LiteralPath $jar)) {
        throw "JDK tools not found below $JdkHome"
    }
} else {
    $javacCommand = Get-Command javac -ErrorAction SilentlyContinue
    $jarCommand = Get-Command jar -ErrorAction SilentlyContinue
    if (-not $javacCommand -or -not $jarCommand) {
        throw "Set JAVA_HOME (or pass -JdkHome) to a JDK containing javac and jar"
    }
    $javac = $javacCommand.Source
    $jar = $jarCommand.Source
}

# The upstream editor subpackage did not compile at v0.13.4 and is unrelated
# to either the player or JSONL adapter.  This matches the upstream makefile,
# which compiles only the top-level player package.
$sources = Get-ChildItem -Recurse (Join-Path $root "src") -Filter *.java |
    Where-Object {
        $_.FullName -notmatch "\\player\\editor\\" -and
        $_.FullName -notmatch "\\src\\teavm\\"
    } |
    ForEach-Object { $_.FullName }

& $javac --release 8 -encoding UTF-8 -d $classes $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }

$resourceTarget = Join-Path $classes "com\cjmalloy\stratego\resource"
New-Item -ItemType Directory -Force -Path $resourceTarget | Out-Null
Copy-Item -Path (Join-Path $root "src\com\cjmalloy\stratego\resource\*") -Destination $resourceTarget -Recurse -Force
Copy-Item -Path (Join-Path $root "src\images") -Destination $classes -Recurse -Force

$outputJar = Join-Path $dist "demon-lattaque.jar"
if (Test-Path -LiteralPath $outputJar) { Remove-Item -LiteralPath $outputJar -Force }
& $jar cfm $outputJar (Join-Path $root "src\Manifest.txt") -C $classes .
if ($LASTEXITCODE -ne 0) { throw "jar failed with exit code $LASTEXITCODE" }

Write-Output $outputJar
