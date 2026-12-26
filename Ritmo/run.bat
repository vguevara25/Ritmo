@echo off
cd /d "%~dp0"
if not exist out mkdir out
javac -d out src\ritmo\*.java || exit /b 1
if "%1"=="test" (
  java -cp out ritmo.SelfTest
) else (
  java -cp out ritmo.Main
)
