# gitfolio PowerShell shortcuts - portable profile module.
# Dot-source this file from your $PROFILE:
#   . "<your gitfolio repo>\scripts\gitfolio-powershell.ps1"
# No API keys or machine-specific absolute paths are stored here.

$script:GitfolioModuleRoot = $null

# 优先级：显式环境变量 > 脚本所在仓库 > 当前目录。
# 这样其他人 clone 后直接 dot-source 即可，不必修改本文件。
if ($env:GITFOLIO_HOME -and (Test-Path (Join-Path $env:GITFOLIO_HOME 'pom.xml'))) {
    $script:GitfolioModuleRoot = (Resolve-Path $env:GITFOLIO_HOME).Path
}
elseif ($PSScriptRoot) {
    $candidate = Split-Path -Parent $PSScriptRoot
    if (Test-Path (Join-Path $candidate 'pom.xml')) {
        $script:GitfolioModuleRoot = $candidate
    }
}
if (-not $script:GitfolioModuleRoot) {
    $here = (Get-Location).Path
    if (Test-Path (Join-Path $here 'pom.xml')) {
        $script:GitfolioModuleRoot = $here
    }
}
if (-not $script:GitfolioModuleRoot) {
    throw 'gitfolio: cannot locate project root. Set $env:GITFOLIO_HOME to the repo root, then dot-source this script again.'
}

$env:GITFOLIO_HOME = $script:GitfolioModuleRoot
if (-not $env:GITFOLIO_JAR -or -not (Test-Path $env:GITFOLIO_JAR)) {
    $env:GITFOLIO_JAR = Join-Path $env:GITFOLIO_HOME 'target\gitfolio-0.1.0-SNAPSHOT.jar'
}

# 单人自用数据默认落在 repo/data/self；可用环境变量覆盖。
if (-not $env:GITFOLIO_SELF_DIR) {
    $env:GITFOLIO_SELF_DIR = Join-Path $env:GITFOLIO_HOME 'data\self'
}
if (-not (Test-Path $env:GITFOLIO_SELF_DIR)) {
    New-Item -ItemType Directory -Path $env:GITFOLIO_SELF_DIR -Force | Out-Null
}
if (-not $env:GITFOLIO_DB_PATH) {
    $env:GITFOLIO_DB_PATH = Join-Path $env:GITFOLIO_SELF_DIR 'gitfolio-self.db'
}
if (-not $env:GITFOLIO_KNOWLEDGE_DIR) {
    $env:GITFOLIO_KNOWLEDGE_DIR = Join-Path $env:GITFOLIO_SELF_DIR 'knowledge'
}

# LLM 凭证只由 GITFOLIO_LLM_API_KEY 环境变量提供；本脚本不保存任何密钥。
function gf {
    if (-not (Test-Path $env:GITFOLIO_JAR)) {
        throw "gitfolio jar not found: $env:GITFOLIO_JAR. Run 'gfbuild' first."
    }
    & java -jar $env:GITFOLIO_JAR @args
}

function gfc { gf capture @args }
function gfs { gf summarize @args }
function gfn { gf note @args }
function gfw { gf weekly @args }

function gfh {
    Write-Output 'gitfolio shortcuts:'
    Write-Output '  gfc --repo .                  capture Git commits'
    Write-Output '  gfs --repo . --latest         summarize the latest capture'
    Write-Output '  gfn --content "text"          save a manual note'
    Write-Output '  gfn --file .\note.md          save a note from a UTF-8 file'
    Write-Output '  gfw --repo . --days 7         generate a weekly review'
    Write-Output '  gfwhere                       show resolved root, jar, DB and knowledge paths'
    Write-Output '  gfbuild                       run Maven Wrapper clean package in the repo root'
    Write-Output '  gfprofile                     print the dot-source line for a PowerShell profile'
    Write-Output ''
    Write-Output 'LLM key is never stored here. Set GITFOLIO_LLM_API_KEY in your environment.'
}

function gfwhere {
    [pscustomobject]@{
        Root      = $env:GITFOLIO_HOME
        Jar       = $env:GITFOLIO_JAR
        Database  = $env:GITFOLIO_DB_PATH
        Knowledge = $env:GITFOLIO_KNOWLEDGE_DIR
    } | Format-List
}

function gfbuild {
    $wrapper = if ($env:OS -eq 'Windows_NT') { '.\mvnw.cmd' } else { './mvnw' }
    Push-Location $env:GITFOLIO_HOME
    try {
        & $wrapper clean package @args
    }
    finally {
        Pop-Location
    }
}

function gfprofile {
    Write-Output '# Add this line to your PowerShell profile ($PROFILE):'
    Write-Output '. "<your gitfolio repo>\scripts\gitfolio-powershell.ps1"'
}
