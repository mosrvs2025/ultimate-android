#!/usr/bin/env python3
"""Makes app/src/vision/assets/towns.txt from GeoNames (CC BY 4.0): python3 scripts/towns.py cities5000.txt admin1CodesASCII.txt
One town a line, the biggest first: name, region, country code, latitude, longitude, people in thousands."""
import sys
region = {l.split('\t')[0]: l.split('\t')[1] for l in open(sys.argv[2], encoding='utf-8')}
out = []
for l in open(sys.argv[1], encoding='utf-8'):
    p = l.rstrip('\n').split('\t')
    # Parts of a town, and places nobody lives in any more.
    if p[7] in ('PPLX', 'PPLH', 'PPLQ', 'PPLW', 'PPLCH'): continue
    n = int(p[14] or 0); out.append((-n, '\t'.join([p[1], region.get(p[8] + '.' + p[10], ''), p[8], '%.2f' % float(p[4]), '%.2f' % float(p[5]), str(max(1, round(n / 1000)))])))
out.sort(); open('app/src/vision/assets/towns.txt', 'w', encoding='utf-8').write('\n'.join(x for _, x in out) + '\n'); print(len(out), 'towns')
