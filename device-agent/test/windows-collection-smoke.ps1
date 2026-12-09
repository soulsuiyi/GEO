$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../src/windows/collect.ps1')

function Assert([bool]$value, [string]$message) {
    if (!$value) { throw $message }
}

$controls = @{
    signedIn = 'signed'; loginRequired = 'login'; newChat = 'newChat'; composer = 'composer'
    send = 'send'; answer = 'answer'; answerReady = 'ready'; answerText = 'body'
}
$script:mode = 'signed'
$script:sent = $false
$script:typed = ''
$script:openedConversation = $false

function Find-TargetWindow($config) {
    if ($script:mode -ne 'closed') { return 'window' }
}

function Find-Visible($root, $selector, [switch]$IncludeOffscreen) {
    if ($selector -eq 'login' -and $script:mode -eq 'login') { return 'login' }
    if ($selector -eq 'signed' -and $script:mode -ne 'login') { return 'signed' }
    if ($selector -eq 'newChat') { return 'newChat' }
    if ($selector -eq 'composer' -and $script:openedConversation) { return 'composer' }
    if ($selector -eq 'send') { return [pscustomobject]@{ Current = @{ IsEnabled = $true } } }
    if ($selector -eq 'answer' -and $script:sent) { return 'answer' }
    if ($selector -eq 'ready' -and $root -eq 'answer' -and $script:sent) { return 'ready' }
    if ($selector -eq 'body' -and $root -eq 'answer' -and $script:sent) { return 'body' }
}

function Invoke-Control($control) {
    if ($control -eq 'newChat') { $script:openedConversation = $true }
    else { $script:sent = $true }
    return $true
}

function Set-ComposerText($control, [string]$text) {
    if ($script:mode -eq 'unsupported') { return $false }
    $script:typed = $text
    return $true
}

function Read-ControlText($control) {
    if ($control -ne 'body') { throw 'Read attempted outside the configured response body' }
    return "first line`nsecond line"
}

$config = @{ selectors = $controls }
$inputData = @{ config = $config; mode = 'verify'; timeoutMs = 3000 }
Assert ((Invoke-Collection $inputData).outcome -eq 'VERIFIED') 'Login verification'
$script:mode = 'login'
Assert ((Invoke-Collection $inputData).outcome -eq 'LOGIN_REQUIRED') 'Expired login verification'
$inputData.mode = 'collect'
$inputData.question = 'fixture question'
Assert ((Invoke-Collection $inputData).failure -eq 'LOGIN_REQUIRED') 'Login prompt pauses collection'
Assert (!$script:sent) 'Do not send when login is required'
$script:mode = 'closed'
Assert ((Invoke-Collection $inputData).failure -eq 'TEMPORARY_FAILURE') 'Closed client permits retry'
$script:mode = 'unsupported'
Assert ((Invoke-Collection $inputData).failure -eq 'PERMANENT_FAILURE') 'Unsupported pattern is reported'
Assert (!$script:sent) 'Do not send when the input pattern is unsupported'
$script:mode = 'signed'
Assert ((Invoke-Collection $inputData).answer -eq "first line`nsecond line") 'Full response from new conversation'
Assert ($script:typed -eq 'fixture question') 'Question passed unchanged'
Write-Output 'WINDOWS_COLLECTION_SMOKE_OK'
