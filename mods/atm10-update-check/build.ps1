param([string]$Version = '1.0.0')
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = "$env:USERPROFILE\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2\bin"
$libs = "$env:USERPROFILE\curseforge\minecraft\Install\libraries"

$first = @(
    "$libs\net\neoforged\neoforge\21.1.266\neoforge-21.1.266-client.jar",
    "$libs\net\minecraft\client\1.21.1-20240808.144430\client-1.21.1-20240808.144430-srg.jar",
    "$libs\net\neoforged\neoforge\21.1.266\neoforge-21.1.266-universal.jar"
)
$rest = Get-ChildItem $libs -Recurse -Filter *.jar |
    Where-Object { $_.FullName -notmatch '\\net\\minecraft\\client\\|\\net\\neoforged\\neoforge\\' } |
    ForEach-Object FullName

$out = "$root\out"
Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory $out | Out-Null
& "$jdk\javac.exe" -proc:none --release 21 -Xlint:all,-processing,-classfile -Werror -cp (($first + $rest) -join ';') -d $out (Get-ChildItem "$root\src" -Recurse -Filter *.java).FullName
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
Copy-Item "$root\resources\*" $out -Recurse -Force

$jar = "$root\atm10-update-check-$Version.jar"
Remove-Item $jar -ErrorAction SilentlyContinue
& "$jdk\jar.exe" --create --file $jar -C $out .
"built $jar"
