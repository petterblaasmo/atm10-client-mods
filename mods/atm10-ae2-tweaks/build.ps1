param([string]$Version = '1.0.0')
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$jdk = "$env:USERPROFILE\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2\bin"
$libs = 'C:\Users\blaas\curseforge\minecraft\Install\libraries'
$instanceMods = 'C:\Users\blaas\curseforge\minecraft\Instances\All the Mods 10 - ATM10 (1)\mods'

$first = @(
    "$libs\net\neoforged\neoforge\21.1.266\neoforge-21.1.266-client.jar",
    "$libs\net\minecraft\client\1.21.1-20240808.144430\client-1.21.1-20240808.144430-srg.jar",
    "$libs\net\neoforged\neoforge\21.1.266\neoforge-21.1.266-universal.jar",
    "$libs\net\fabricmc\sponge-mixin\0.16.4+mixin.0.8.7\sponge-mixin-0.16.4+mixin.0.8.7.jar",
    (Get-ChildItem $instanceMods -Filter 'appliedenergistics2-*.jar' | Select-Object -First 1).FullName
)
$rest = Get-ChildItem $libs -Recurse -Filter *.jar |
    Where-Object { $_.FullName -notmatch '\\net\\minecraft\\client\\|\\net\\neoforged\\neoforge\\|sponge-mixin' } |
    ForEach-Object FullName

$out = "$root\out"
Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory $out | Out-Null
& "$jdk\javac.exe" -proc:none --release 21 -nowarn -cp (($first + $rest) -join ';') -d $out (Get-ChildItem "$root\src" -Recurse -Filter *.java).FullName
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
Copy-Item "$root\resources\*" $out -Recurse -Force

$jar = "$root\atm10-ae2-tweaks-$Version.jar"
Remove-Item $jar -ErrorAction SilentlyContinue
& "$jdk\jar.exe" --create --file $jar -C $out .
"built $jar"
