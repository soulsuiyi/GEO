$ErrorActionPreference = 'Stop'
[Console]::InputEncoding = [Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)

Add-Type -AssemblyName UIAutomationClient
Add-Type -AssemblyName UIAutomationTypes

function Find-TargetWindow($config) {
    $processName = [IO.Path]::GetFileNameWithoutExtension([string]$config.executablePath)
    $session = [Diagnostics.Process]::GetCurrentProcess().SessionId
    # Match both the executable and the exact visible title in this Windows session.
    $targets = @(Get-Process -Name $processName -ErrorAction SilentlyContinue | Where-Object {
        $_.SessionId -eq $session -and $_.MainWindowHandle -ne 0 -and
        $_.Path -ieq $config.executablePath -and $_.MainWindowTitle -ceq $config.windowTitle
    })
    if ($targets.Count -ne 1) { return $null }
    return [Windows.Automation.AutomationElement]::FromHandle($targets[0].MainWindowHandle)
}

function Find-Visible($root, $selector, [switch]$IncludeOffscreen) {
    if ($null -eq $root -or $null -eq $selector) { return $null }
    $conditions = @()
    if ($selector.automationId) {
        $conditions += [Windows.Automation.PropertyCondition]::new(
            [Windows.Automation.AutomationElement]::AutomationIdProperty, [string]$selector.automationId)
    }
    if ($selector.name) {
        $conditions += [Windows.Automation.PropertyCondition]::new(
            [Windows.Automation.AutomationElement]::NameProperty, [string]$selector.name)
    }
    if (!$conditions.Count) { return $null }
    $condition = if ($conditions.Count -eq 1) { $conditions[0] } else {
        [Windows.Automation.AndCondition]::new([Windows.Automation.Condition[]]$conditions)
    }

    $matches = $root.FindAll([Windows.Automation.TreeScope]::Descendants, $condition)
    $found = $null
    foreach ($element in $matches) {
        if (!$IncludeOffscreen -and $element.Current.IsOffscreen) { continue }
        if ($null -ne $found) { throw 'Ambiguous control' }
        $found = $element
    }
    return $found
}

function Get-LoginState($window, $selectors, $until) {
    while ([DateTime]::UtcNow -lt $until) {
        if (Find-Visible $window $selectors.loginRequired) { return 'LOGIN_REQUIRED' }
        if (Find-Visible $window $selectors.signedIn) { return 'VERIFIED' }
        Start-Sleep -Milliseconds 250
    }
    return 'CHECK_FAILED'
}

function Invoke-Control($control) {
    $pattern = $null
    if (!$control.Current.IsEnabled -or
        !$control.TryGetCurrentPattern([Windows.Automation.InvokePattern]::Pattern, [ref]$pattern)) { return $false }
    $pattern.Invoke()
    return $true
}

function Set-ComposerText($control, [string]$text) {
    $pattern = $null
    if (!$control.Current.IsEnabled -or
        !$control.TryGetCurrentPattern([Windows.Automation.ValuePattern]::Pattern, [ref]$pattern) -or
        $pattern.Current.IsReadOnly) { return $false }
    $pattern.SetValue($text)
    return $true
}

function Read-ControlText($control) {
    $pattern = $null
    if ($control.TryGetCurrentPattern([Windows.Automation.TextPattern]::Pattern, [ref]$pattern)) {
        return $pattern.DocumentRange.GetText(200001)
    }
    if ($control.TryGetCurrentPattern([Windows.Automation.ValuePattern]::Pattern, [ref]$pattern)) {
        return $pattern.Current.Value
    }
    if ($control.Current.ControlType -eq [Windows.Automation.ControlType]::Text) {
        return $control.Current.Name
    }
    return ''
}

function Invoke-Collection($inputData) {
    $config = $inputData.config
    $selectors = $config.selectors
    $deadline = [DateTime]::UtcNow.AddMilliseconds([int]$inputData.timeoutMs)
    $window = Find-TargetWindow $config
    if (!$window) {
        if ($inputData.mode -eq 'verify') { return @{ outcome = 'CHECK_FAILED'; diagnostic = 'CLIENT_UNAVAILABLE' } }
        return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'CLIENT_UNAVAILABLE' }
    }
    $loginUntil = [DateTime]::UtcNow.AddSeconds(10)
    if ($deadline -lt $loginUntil) { $loginUntil = $deadline }
    $state = Get-LoginState $window $selectors $loginUntil
    if ($inputData.mode -eq 'verify') { return @{ outcome = $state } }
    if ($state -eq 'LOGIN_REQUIRED') { return @{ failure = $state } }
    if ($state -ne 'VERIFIED') { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'CONTROL_NOT_FOUND' } }
    if ([DateTime]::UtcNow -ge $deadline) { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'LEASE_EXPIRED' } }

    $newChat = Find-Visible $window $selectors.newChat
    if (!$newChat) { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'CONTROL_NOT_FOUND' } }
    if (!(Invoke-Control $newChat)) { return @{ failure = 'PERMANENT_FAILURE'; diagnostic = 'CONTROL_UNSUPPORTED' } }
    # Wait for the previous conversation to disappear before submitting a new question.
    $composer = $null
    $composeUntil = [DateTime]::UtcNow.AddSeconds(8)
    while ([DateTime]::UtcNow -lt $composeUntil -and [DateTime]::UtcNow -lt $deadline) {
        if (Find-Visible $window $selectors.loginRequired) { return @{ failure = 'LOGIN_REQUIRED' } }
        $composer = Find-Visible $window $selectors.composer
        if ($composer -and !(Find-Visible $window $selectors.answer -IncludeOffscreen)) { break }
        $composer = $null
        Start-Sleep -Milliseconds 250
    }
    if ([DateTime]::UtcNow -ge $deadline) { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'LEASE_EXPIRED' } }
    if (!$composer) { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'CONTROL_NOT_FOUND' } }
    if (!(Set-ComposerText $composer ([string]$inputData.question))) { return @{ failure = 'PERMANENT_FAILURE'; diagnostic = 'CONTROL_UNSUPPORTED' } }
    $sendUntil = [DateTime]::UtcNow.AddSeconds(5)
    $send = $null
    while ([DateTime]::UtcNow -lt $sendUntil -and [DateTime]::UtcNow -lt $deadline) {
        if (Find-Visible $window $selectors.loginRequired) { return @{ failure = 'LOGIN_REQUIRED' } }
        $send = Find-Visible $window $selectors.send
        if ($send -and $send.Current.IsEnabled) { break }
        $send = $null
        Start-Sleep -Milliseconds 250
    }
    if ([DateTime]::UtcNow -ge $deadline) { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'LEASE_EXPIRED' } }
    if (!$send) { return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'CONTROL_NOT_FOUND' } }
    if (!(Invoke-Control $send)) { return @{ failure = 'PERMANENT_FAILURE'; diagnostic = 'CONTROL_UNSUPPORTED' } }

    while ([DateTime]::UtcNow -lt $deadline) {
        if (Find-Visible $window $selectors.loginRequired) { return @{ failure = 'LOGIN_REQUIRED' } }
        try {
            $answer = Find-Visible $window $selectors.answer
            if ($answer -and (Find-Visible $answer $selectors.answerReady)) {
                $body = if ($selectors.answerText) { Find-Visible $answer $selectors.answerText } else { $answer }
                if ($body) {
                    $text = [string](Read-ControlText $body)
                    if ($text.Length -gt 200000) { return @{ failure = 'PERMANENT_FAILURE'; diagnostic = 'ANSWER_INVALID' } }
                    if ($text.Trim()) { return @{ answer = $text.Trim() } }
                }
            }
        } catch [Windows.Automation.ElementNotAvailableException] {
            # The application may recreate the answer element while updating it.
        }
        Start-Sleep -Milliseconds 300
    }
    return @{ failure = 'TEMPORARY_FAILURE'; diagnostic = 'ANSWER_TIMEOUT' }
}

if ($MyInvocation.InvocationName -eq '.') { return }

try {
    $inputData = [Console]::In.ReadToEnd() | ConvertFrom-Json
    $result = Invoke-Collection $inputData
    [Console]::WriteLine(($result | ConvertTo-Json -Compress))
} catch {
    if ($inputData.mode -eq 'verify') { [Console]::WriteLine('{"outcome":"CHECK_FAILED","diagnostic":"CONTROL_NOT_FOUND"}') }
    else { [Console]::WriteLine('{"failure":"TEMPORARY_FAILURE","diagnostic":"CONTROL_NOT_FOUND"}') }
}
