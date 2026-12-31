#!/usr/bin/env python3
"""Makes app/src/vision/assets/foods.txt from the USDA's FNDDS table (public domain, CC0).

usage: python3 -I scripts/foods.py FOLDER   (the unpacked FoodData_Central_survey_food_csv_2024-10-31.zip from
https://fdc.nal.usda.gov/download-datasets)

A line: name, other names, kcal, protein, carbs, fat, fiber, sugar, sodium mg (all in 100 g), usual grams, then portions as words=grams.
"""
import csv, os, re, sys
d = sys.argv[1]; here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def rows(n):
    with open(os.path.join(d, n), encoding='utf-8-sig', newline='') as f: yield from csv.DictReader(f)
IDS = ['208', '203', '205', '204', '291', '269', '307']
nbr = {r['id']: r['nutrient_nbr'].split('.')[0] for r in rows('nutrient.csv')}
have = {n for r in rows('food_nutrient.csv') for n in [r['nutrient_id']]}
def key(i): return i if i in IDS else nbr.get(i)
food = {r['fdc_id']: r['description'] for r in rows('food.csv')}
nut = {}
for r in rows('food_nutrient.csv'):
    k = key(r['nutrient_id'])
    if k in IDS: nut.setdefault(r['fdc_id'], {})[k] = float(r['amount'] or 0)
port, usual = {}, {}
for r in rows('food_portion.csv'):
    g = float(r['gram_weight'] or 0); w = r['portion_description'].strip()
    if g <= 0: continue
    if w.lower().startswith('quantity not'): usual[r['fdc_id']] = g
    elif not re.search(r'guideline|as consumed', w, re.I): port.setdefault(r['fdc_id'], []).append((w, g))
also = {}
for r in rows('food_attribute.csv'):
    v = (r.get('value') or '').strip()
    if r.get('food_attribute_type_id') == '1001' and v: also.setdefault(r['fdc_id'], []).append(v)
cl = lambda s: re.sub(r'\s+', ' ', re.sub(r'[\t|=]', ' ', s)).strip()
n = lambda x: ('%.1f' % x).rstrip('0').rstrip('.')
out = []
for i, name in food.items():
    q = nut.get(i, {})
    if '208' not in q or i not in usual and i not in port: continue
    if re.match(r'(Milk, human|Infant formula|Breast)', name): continue
    p = port.get(i, []); u = usual.get(i) or p[0][1]
    out.append('\t'.join([cl(name), cl('; '.join(also.get(i, [])))[:400], *(n(q.get(k, 0)) for k in IDS), n(u), '|'.join(f'{cl(w)}={n(g)}' for w, g in p[:8])]))
out.sort(key=str.lower)
f = os.path.join(here, 'app/src/vision/assets/foods.txt'); os.makedirs(os.path.dirname(f), exist_ok=True)
open(f, 'w', encoding='utf-8', newline='\n').write('\n'.join(out) + '\n'); print(len(out), 'foods,', os.path.getsize(f), 'bytes')
