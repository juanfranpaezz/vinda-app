# PowerShell script to generate a strong JWT secret key for VINDA
# Usage: .\generate-jwt-secret.ps1

Write-Host "Generating JWT secret key..." -ForegroundColor Green

# Generate 32 random bytes and convert to Base64
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$secret = [Convert]::ToBase64String($bytes)

Write-Host ""
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host "JWT Secret Key Generated:" -ForegroundColor Cyan
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host $secret -ForegroundColor Yellow
Write-Host "==========================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "Add this to your environment variables:" -ForegroundColor Green
Write-Host "  `$env:JWT_SECRET = `"$secret`"" -ForegroundColor White
Write-Host ""
Write-Host "Or add to your .env file:" -ForegroundColor Green
Write-Host "  JWT_SECRET=$secret" -ForegroundColor White
Write-Host ""
Write-Host "IMPORTANT: Keep this secret secure and never commit it to version control!" -ForegroundColor Red

