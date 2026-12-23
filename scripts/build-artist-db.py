#!/usr/bin/env python3
"""Builds app/src/main/assets/artists.tsv from Wikidata (CC0): the best-known music artists of each country.
"Best known" is approximated by the number of Wikipedia editions that describe the artist.
Line format: name <TAB> other names separated by | ."""
import json, os, sys, time, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed, TimeoutError as Late

AGENT = {'User-Agent': 'GagMusic-artist-db/1.0 (https://github.com/gagaladie08-pixel/GagMusic)'}
BIG = {'Q30', 'Q145', 'Q142', 'Q884'}  # USA, UK, France, South Korea
LATIN = {'Q96', 'Q155', 'Q414', 'Q739', 'Q298', 'Q419', 'Q717', 'Q736', 'Q750', 'Q733', 'Q77', 'Q241', 'Q786',
         'Q774', 'Q783', 'Q811', 'Q804', 'Q792', 'Q800'}
OCCUPATIONS = 'wd:Q177220 wd:Q2252262 wd:Q130857 wd:Q488205 wd:Q753110 wd:Q183945'  # singer, rapper, DJ, ...
LANGS = ['en', 'fr', 'es', 'pt', 'ko', 'ja']


BUDGET = 60 * 60  # seconds for the country queries: what is found by then is saved


def get(url, data=None, tries=4):
    for attempt in range(tries):
        try:
            request = urllib.request.Request(url, data=data, headers={**AGENT, 'Accept': 'application/json'})
            with urllib.request.urlopen(request, timeout=90) as response:
                return json.load(response)
        except Exception as error:
            print('retry', attempt + 1, error, file=sys.stderr)
            time.sleep(5 * (attempt + 1))
    return None


def sparql(query):
    result = get('https://query.wikidata.org/sparql', urllib.parse.urlencode({'query': query}).encode(), tries=2)
    time.sleep(1)
    return None if result is None else result['results']['bindings']


def ids(country, minimum):
    """(sitelinks, id) of the country's artists described by at least [minimum] editions."""
    found = {}
    queries = [
        f'?a wdt:P27 wd:{country}; wikibase:sitelinks ?n. FILTER(?n >= {minimum}) ?a wdt:P106 ?o. VALUES ?o {{ {OCCUPATIONS} }}',
        f'?a wdt:P495 wd:{country}; wikibase:sitelinks ?n. FILTER(?n >= {minimum}) ?a wdt:P31 ?t. VALUES ?t {{ wd:Q215380 wd:Q5741069 wd:Q641066 wd:Q216337 }}',
    ]
    ok = True
    for where in queries:
        rows = sparql('SELECT DISTINCT ?a ?n WHERE { ' + where + ' }')
        if rows is None:
            ok = False
            continue
        for row in rows:
            found[row['a']['value'].rsplit('/', 1)[1]] = int(row['n']['value'])
    return found, ok


def top(country, wanted):
    best = {}
    for minimum in (40, 20, 10, 5, 2, 1):
        found, ok = ids(country, minimum)
        best.update(found)
        if len(best) >= wanted or not ok:
            break
    return [key for key, _ in sorted(best.items(), key=lambda item: -item[1])[:wanted]]


def main():
    countries = [row['c']['value'].rsplit('/', 1)[1] for row in sparql(
        'SELECT ?c WHERE { ?c wdt:P31 wd:Q3624078 . FILTER NOT EXISTS { ?c wdt:P576 ?end } }') or []]
    if len(countries) < 150:
        sys.exit('country list unavailable')
    # Wikidata allows a few queries at once; countries are independent.
    pool = ThreadPoolExecutor(max_workers=4)
    jobs = {pool.submit(top, c, 150 if c in BIG | LATIN else 50): c
            for c in sorted(set(countries), key=lambda c: c not in BIG | LATIN)}
    results = {}
    try:
        for job in as_completed(jobs, timeout=BUDGET):
            results[jobs[job]] = job.result()
            print(len(results), '/', len(jobs), jobs[job], len(results[jobs[job]]), flush=True)
    except Late:
        missing = sorted(set(jobs.values()) - set(results))
        print('::warning::countries left out for lack of time:', ' '.join(missing))
    pool.shutdown(wait=False, cancel_futures=True)
    chosen = [artist for country in sorted(results) for artist in results[country]]
    chosen = list(dict.fromkeys(chosen))
    lines = []
    for start in range(0, len(chosen), 50):
        url = 'https://www.wikidata.org/w/api.php?' + urllib.parse.urlencode({
            'action': 'wbgetentities', 'ids': '|'.join(chosen[start:start + 50]), 'props': 'labels|aliases',
            'languages': '|'.join(LANGS), 'format': 'json'})
        data = get(url)
        if data is None:
            sys.exit('names unavailable')
        for entity in data.get('entities', {}).values():
            labels = entity.get('labels', {})
            names = [labels[lang]['value'] for lang in LANGS if lang in labels]
            if not names:
                continue
            for lang in LANGS:
                names += [alias['value'] for alias in entity.get('aliases', {}).get(lang, [])[:6]]
            names = list(dict.fromkeys(n.replace('\t', ' ').replace('|', ' ') for n in names))
            lines.append(names[0] + '\t' + '|'.join(names[1:]))
    if len(lines) < 3000:
        sys.exit(f'only {len(lines)} artists: not saved')
    with open('app/src/main/assets/artists.tsv', 'w', encoding='utf-8') as output:
        output.write('\n'.join(sorted(lines, key=str.lower)) + '\n')
    print('saved', len(lines))


if __name__ == '__main__':
    main()
    sys.stdout.flush()
    os._exit(0)  # do not wait for queries still running past the budget
