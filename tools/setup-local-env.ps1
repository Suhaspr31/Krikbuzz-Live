$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$samplePath = Join-Path $root '.env.example'
$envPath = Join-Path $root '.env'

if (Test-Path -LiteralPath $envPath) {
    throw 'Refusing to overwrite the existing .env file. Keep its local credentials or edit it deliberately.'
}

$template = [System.IO.File]::ReadAllText($samplePath)
$databaseBytes = [byte[]]::new(32)
$jwtBytes = [byte[]]::new(32)
[System.Security.Cryptography.RandomNumberGenerator]::Fill($databaseBytes)
[System.Security.Cryptography.RandomNumberGenerator]::Fill($jwtBytes)
$databasePassword = [Convert]::ToBase64String($databaseBytes)
$jwtSecret = [Convert]::ToBase64String($jwtBytes)

$template = $template.Replace('POSTGRES_PASSWORD=', "POSTGRES_PASSWORD=$databasePassword")
$template = $template.Replace('DATABASE_PASSWORD=', "DATABASE_PASSWORD=$databasePassword")
$template = $template.Replace('JWT_SECRET_BASE64=', "JWT_SECRET_BASE64=$jwtSecret")
[System.IO.File]::WriteAllText($envPath, $template, [System.Text.UTF8Encoding]::new($false))

Write-Output 'Created ignored .env with generated local database and JWT secrets.'
