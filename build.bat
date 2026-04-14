@echo off
echo Compilando plugin com Docker + Maven...
echo.
docker run --rm -v "%cd%:/build" -w /build maven:3.9.6-eclipse-temurin-21 mvn clean package -DskipTests
if %ERRORLEVEL% EQU 0 (
    echo.
    echo ========================================
    echo  Sucesso! JAR gerado em:
    echo  target\myplugin-1.0.0.jar
    echo  Copie para a pasta plugins/ do servidor
    echo ========================================
) else (
    echo.
    echo ========================================
    echo  FALHA na compilacao! Veja o erro acima.
    echo ========================================
)
pause
