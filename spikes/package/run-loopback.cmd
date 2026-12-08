@echo off
rem Spike 0.4: two minutes of mic and system audio. Start a Teams test call first.
cd /d "%~dp0"
echo Join a Teams test call with your headset, then continue.
echo Tell the other side you are recording. Do not use a real meeting.
pause
spike-loopback.exe --seconds 120
echo Listen to spike-results\me.wav and spike-results\others.wav.
echo Share only loopback.json, not the recordings.
pause
