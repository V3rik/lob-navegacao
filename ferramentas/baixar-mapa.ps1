# Baixa o mapa offline (arquivo .pmtiles) do Brasil inteiro ou de um estado.
# Fonte: build diário do Protomaps (dados do OpenStreetMap). Só baixa o pedaço da região pedida.
#
# Exemplos (no PowerShell, dentro da pasta NAVEGADOR-OFFLINE):
#   .\ferramentas\baixar-mapa.ps1 -Regiao sp
#   .\ferramentas\baixar-mapa.ps1 -Regiao brasil
#   .\ferramentas\baixar-mapa.ps1 -BBox "-46.9,-23.8,-46.3,-23.3" -Nome saopaulo-cidade
#
# Depois copie o arquivo da pasta "mapas" para o pendrive/cartão da multimídia.

param(
    [string]$Regiao = "sp",
    [string]$BBox = "",
    [string]$Nome = "",
    [int]$MaxZoom = 15
)

$ErrorActionPreference = "Stop"
$regioes = @{
    "brasil" = "-74.0,-33.8,-34.7,5.3"
    "sp" = "-53.2,-25.4,-44.1,-19.7"
    "rj" = "-44.9,-23.4,-40.9,-20.7"
    "mg" = "-51.1,-22.95,-39.8,-14.2"
    "pr" = "-54.7,-26.8,-48.0,-22.5"
    "sc" = "-53.9,-29.4,-48.3,-25.9"
    "rs" = "-57.7,-33.8,-49.6,-27.0"
    "ba" = "-46.7,-18.4,-37.3,-8.5"
    "go-df" = "-53.3,-19.6,-45.9,-12.3"
    "es" = "-41.9,-21.4,-39.6,-17.8"
    "pe" = "-41.4,-9.5,-34.8,-7.2"
    "ce" = "-41.5,-7.9,-37.2,-2.7"
}

$raiz = Split-Path -Parent $PSScriptRoot
$bin = Join-Path $PSScriptRoot "bin"
$saida = Join-Path $raiz "mapas"
New-Item -ItemType Directory -Force $bin, $saida | Out-Null

if ($BBox -eq "") {
    if (-not $regioes.ContainsKey($Regiao)) { throw "Região desconhecida: $Regiao. Use: $($regioes.Keys -join ', ') ou -BBox" }
    $BBox = $regioes[$Regiao]
}
if ($Nome -eq "") { $Nome = if ($Regiao) { $Regiao } else { "mapa" } }

# 1) Ferramenta pmtiles (oficial do Protomaps)
$exe = Join-Path $bin "pmtiles.exe"
if (-not (Test-Path $exe)) {
    Write-Host "Baixando a ferramenta pmtiles..."
    $zip = Join-Path $bin "pmtiles.zip"
    Invoke-WebRequest "https://github.com/protomaps/go-pmtiles/releases/download/v1.31.2/go-pmtiles_1.31.2_Windows_x86_64.zip" -OutFile $zip
    Expand-Archive $zip -DestinationPath $bin -Force
    Remove-Item $zip
}

# 2) Build mais recente do mapa-múndi do Protomaps
$builds = Invoke-RestMethod "https://build-metadata.protomaps.dev/builds.json"
$ultimo = ($builds | Sort-Object key | Select-Object -Last 1).key
Write-Host "Usando o mapa de $ultimo · região $Nome ($BBox) · zoom até $MaxZoom"

# 3) Extrai só a região pedida
$arquivo = Join-Path $saida "$Nome.pmtiles"
& $exe extract "https://build.protomaps.com/$ultimo" $arquivo "--bbox=$BBox" "--maxzoom=$MaxZoom" "--download-threads=4"
if ($LASTEXITCODE -ne 0) { throw "Falhou a extração" }
$mb = [math]::Round((Get-Item $arquivo).Length / 1MB)
Write-Host "Pronto: $arquivo ($mb MB)"
