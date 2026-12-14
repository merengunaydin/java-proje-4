@echo off
cd /d "%~dp0"
if not exist target\campus-food.jar call mvnw.cmd -q package -DskipTests
java -jar target\campus-food.jar simulate %*
