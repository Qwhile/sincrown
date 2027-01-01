"""Check the endgame rows of a single NeoForge GameTest server log."""
from pathlib import Path
from statistics import mean
import re
import sys
from math import isfinite

paths = 'GLUTTONY SLOTH GREED LUST ENVY WRATH PRIDE'.split()
raw = Path(sys.argv[1] if len(sys.argv)>1 else 'build/gameTestServer/logs/latest.log').read_bytes()
text = raw.decode('utf-16' if raw.startswith(b'\xff\xfe') else 'utf-8', errors='replace')
rows = {}
for metric, path, value in re.findall(r'PATH_(?:DPS|TANK) 3300 (boss|pack|8|12) (\w+) (\S+)', text):
    if (metric, path) in rows:
        sys.exit('Duplicate sample; provide a single run')
    number = float(value)
    if not isfinite(number) or number <= 0 or (metric in ('8', '12') and number > 240):
        sys.exit(f'Invalid {metric} sample for {path}: {value}')
    rows[metric, path] = number

samples = {}
for path in paths:
    for metric in ('boss', 'pack', '8', '12'):
        if (metric, path) not in rows:
            sys.exit(f'Missing {metric} sample for {path}; check the full GameTest log')
    survival = (rows['8', path] + rows['12', path]) / 480
    samples[path] = (rows['boss', path], rows['pack', path], survival)
averages = list(map(mean, zip(*samples.values())))
ok = 95 <= averages[0] <= 105
print('Path         Boss    Pack   Alive    Score')
for path, values in samples.items():
    score = sum(w*x/m for w,x,m in zip((45,30,25), values, averages))
    print(f'{path:10} {values[0]:6.2f} {values[1]:7.2f} {values[2]:7.1%} {score:8.2f}')
    ok &= 90 <= score <= 110
print(f'Mean Boss DPS: {averages[0]:.2f}')
if not ok:
    sys.exit('Expected mean boss DPS 95–105 and each score 90–110')
