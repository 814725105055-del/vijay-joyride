"""Report prerequisites without installing tools or changing machine permissions."""
import os
from pathlib import Path
import shutil
import subprocess
import sys

def output(command):
    try:
        result = subprocess.run(command, capture_output=True, text=True, timeout=30)
        return (result.stdout + result.stderr).strip(), result.returncode
    except (OSError, subprocess.TimeoutExpired) as exc:
        return str(exc), 1

errors = []
for executable in ('java', 'gradle'):
    path = shutil.which(executable)
    if not path:
        errors.append(f'{executable} was not found in PATH')
    else:
        command = [path, '-version' if executable == 'java' else '--version']
        if os.name == 'nt' and path.lower().endswith(('.bat', '.cmd')):
            command = ['cmd.exe', '/c', *command]
        info, code = output(command)
        print(info)
        if code:
            errors.append(f'{executable} could not run')
sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
if not sdk:
    properties = Path('local.properties')
    if properties.is_file():
        for line in properties.read_text(encoding='utf-8').splitlines():
            if line.startswith('sdk.dir='):
                sdk = line.split('=', 1)[1].replace(r'\\:', ':').replace(r'\\\\', '\\')
                break
if not sdk or not (Path(sdk) / 'platforms' / 'android-35' / 'android.jar').is_file():
    errors.append('Android SDK Platform 35 not found; configure ANDROID_HOME or sdk.dir.')
else:
    print(f'Android SDK: {sdk}')
if not shutil.which('adb'):
    print('Optional for install: add Android platform-tools (adb) to PATH.')
if errors:
    print('Missing prerequisites:')
    for message in errors:
        print(' - ' + message)
    sys.exit(1)
print('Development prerequisites available.')
