@echo off
rem RJC on the command line. Needs a JDK 22 or newer as java.
java -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -cp "%~dp0..\lib\*" dev.rjc.compiler.Rjc %*
exit /b %ERRORLEVEL%
