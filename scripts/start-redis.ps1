# 下载 Redis 8.10.3（社区 Windows 构建，非官方）并在 6380 端口启动
# 不需要管理员权限，不改动电脑上已有的 Redis
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$version = '8.10.3'
$port = 6380
$name = "Redis-$version-Windows-x64-msys2"
$url = "https://github.com/redis-windows/redis-windows/releases/download/$version/$name.zip"
$sha256 = 'AF16DF340525B431E9EC8DABFD625D5E7A233F82805B5418819904EA909C447F'
$root = Join-Path $env:LOCALAPPDATA "ces-redis\$version"
$zip = Join-Path $root "$name.zip"

if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) {
    Write-Host "$port 端口已经有程序在监听，没有重复启动。"
    exit 0
}

$server = Get-ChildItem $root -Recurse -Filter redis-server.exe -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $server) {
    New-Item -ItemType Directory -Force $root | Out-Null
    Write-Host "正在下载 Redis $version ..."
    Invoke-WebRequest -Uri $url -OutFile $zip -UseBasicParsing
    if ((Get-FileHash $zip -Algorithm SHA256).Hash -ne $sha256) {
        Remove-Item $zip
        throw '下载的文件校验不一致，已删除，请检查网络后重试。'
    }
    Expand-Archive $zip -DestinationPath $root -Force
    $server = Get-ChildItem $root -Recurse -Filter redis-server.exe | Select-Object -First 1
}

Write-Host "启动 Redis $version，端口 $port。保持本窗口打开，按 Ctrl+C 停止。"
Write-Host "应用的程序实参需要加：--spring.data.redis.port=$port"
Set-Location $server.DirectoryName
& $server.FullName --port $port --bind 127.0.0.1
