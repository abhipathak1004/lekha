@echo off
rem Records 60 seconds from the default microphone into sample_60s.wav.
cd /d "%~dp0"
echo Speak for 60 seconds: some English, some Hindi, some Hinglish.
echo Use your own words. Do not read anything confidential.
pause
spike-loopback.exe --sample --seconds 60
pause
