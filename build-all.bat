@echo off
rem Builds the mod for every Minecraft version in versions\. Jars land in build\<version>\libs.
for %%f in (versions\*.properties) do (
	call gradlew.bat build -Pmc=%%~nf || exit /b 1
)
