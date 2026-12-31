# Signe l'appli construite et testee par GitHub, puis l'installe ou la publie.
# A lancer sur le PC qui a la cle : dossier contenant signature.properties et la cle.
#   publier.ps1 -Cle C:\chemin -Execution 123             signe seulement
#   publier.ps1 -Cle C:\chemin -Publier                   publie la derniere construction reussie de main
param([Parameter(Mandatory)][string]$Cle, [string]$Execution, [switch]$Publier)
$ErrorActionPreference = 'Stop'
$depot = 'MikeDns/Lyrics-Together'
$empreinte = '20a46a19030f13abe854b5011a955baf80c06057af96ce47c1bf0ac578cc3f96'  # certificat des applis installees (public)

if ($Publier) {
    # Une publication part toujours de main, jamais d'une branche en cours.
    $run = gh run list -R $depot -w verifier.yml -b main -e push -s success -L 1 --json databaseId,headSha | ConvertFrom-Json
    if (-not $run) { throw 'Aucune construction reussie sur main.' }
    $Execution = $run[0].databaseId
}
if (-not $Execution) { throw 'Indiquez -Execution ou -Publier.' }

$dossier = Join-Path $Cle "sorties\$Execution"
New-Item -ItemType Directory -Force $dossier | Out-Null
$brut = Join-Path $dossier 'app-release-unsigned.apk'
if (-not (Test-Path $brut)) {
    gh run download $Execution -R $depot -n appli-non-signee -D $dossier
    if ($LASTEXITCODE) { throw 'Telechargement impossible.' }
}

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$outils = (Get-ChildItem "$sdk\build-tools" -Directory | Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1).FullName
$infos = (& "$outils\aapt2.exe" dump badging $brut) -join "`n"
$version = [regex]::Match($infos, "versionName='([^']+)'").Groups[1].Value
if ($infos -notmatch "package: name='com.lyricpilote.app'" -or -not $version) { throw 'Ce fichier n''est pas l''appli attendue.' }

$p = @{}
Get-Content (Join-Path $Cle 'signature.properties') | ForEach-Object { if ($_ -match '^\s*(\w+)\s*=\s*(.*?)\s*$') { $p[$matches[1]] = $matches[2] } }
$magasin = $p.storeFile -replace '\\\\', '\' -replace '\\:', ':'
if (-not [IO.Path]::IsPathRooted($magasin)) { $magasin = Join-Path $Cle $magasin }
$apk = Join-Path $dossier "Lyrics-Together-$version.apk"
# Les mots de passe passent par l'environnement : ils n'apparaissent ni a l'ecran ni dans la liste des processus.
$env:LT_KS = $p.storePassword; $env:LT_CLE = $p.keyPassword
try {
    & "$outils\apksigner.bat" sign --ks $magasin --ks-key-alias $p.keyAlias --ks-pass env:LT_KS --key-pass env:LT_CLE --out $apk $brut
    if ($LASTEXITCODE) { throw 'La signature a echoue.' }
} finally { $env:LT_KS = $null; $env:LT_CLE = $null }
$certificat = (& "$outils\apksigner.bat" verify --print-certs $apk) -join "`n"
if ($LASTEXITCODE -or $certificat -notmatch $empreinte) { throw 'Mauvaise signature : rien n''a ete publie.' }
"Version $version signee : $apk"

if ($Publier) {
    # Ce que l'appli montre dans sa fenetre de mise a jour.
    $notes = Join-Path $dossier 'NOUVEAUTES.md'
    curl.exe -sSfL -o $notes "https://raw.githubusercontent.com/$depot/$($run[0].headSha)/NOUVEAUTES.md"
    if ($LASTEXITCODE) { throw 'NOUVEAUTES.md introuvable.' }
    gh release create "v$version" $apk -R $depot --title "Lyrics Together $version" --notes-file $notes --target $run[0].headSha
    if ($LASTEXITCODE) { throw 'La publication a echoue.' }
}
