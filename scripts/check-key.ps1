$key = [Environment]::GetEnvironmentVariable('ANTHROPIC_API_KEY','User')
if ($null -eq $key) {
  Write-Output "MISSING"
  exit 1
}
Write-Output ("Length=" + $key.Length)
Write-Output ("Prefix=" + $key.Substring(0,12) + "...")
