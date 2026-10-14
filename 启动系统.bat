@echo off
title 智练健身系统 - 一键启动
cd /d "%~dp0"

echo ================================================
echo            智练健身系统 一键启动
echo ================================================

REM ---------- 后端(8080) ----------
netstat -ano | findstr ":8080" | findstr "LISTENING" >nul
if %errorlevel%==0 (
    echo [后端] 8080 端口已在监听,跳过启动
) else (
    echo [后端] 正在启动 Spring Boot,首次约需 30-60 秒...
    start "智练健身-后端8080" cmd /k "cd /d %~dp0smartfit_backend && mvnw.cmd spring-boot:run"
)

REM ---------- 前端(5173) ----------
netstat -ano | findstr ":5173" | findstr "LISTENING" >nul
if %errorlevel%==0 (
    echo [前端] 5173 端口已在监听,跳过启动
) else (
    echo [前端] 正在启动 Vite 开发服务器...
    start "智练健身-前端5173" cmd /k "cd /d %~dp0smartfit_frontend && npm run dev"
)

REM ---------- 等待前端就绪后打开浏览器 ----------
echo [浏览器] 等待前端就绪...
set /a tries=0
:waitloop
ping -n 4 127.0.0.1 >nul
curl -s -o nul http://localhost:5173/
if %errorlevel%==0 goto open
set /a tries+=1
if %tries% lss 40 goto waitloop
echo [警告] 前端等待超时,仍将打开浏览器,请稍后手动刷新

:open
start "" http://localhost:5173/
echo.
echo ================================================
echo   已打开 http://localhost:5173/
echo   后端接口文档: http://localhost:8080/swagger-ui.html
echo   关闭对应窗口即可停止 前端/后端 服务
echo ================================================
ping -n 11 127.0.0.1 >nul
