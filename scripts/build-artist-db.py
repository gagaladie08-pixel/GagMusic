#!/usr/bin/env python3
"""Builds app/src/main/assets/artists.tsv from Wikidata (CC0): the best-known music artists of each country.
"Best known" is approximated by the number of Wikipedia editions that describe the artist.
Line format: name <TAB> other names separated by | ."""
import json, os, sys, time, urllib.parse, urllib.request

AGENT = {'User-Agent': 'GagMusic-artist-db/1.0 (https://github.com/gagaladie08-pixel/GagMusic)'}
BIG = {'Q30', 'Q145', 'Q142', 'Q884'}  # USA, UK, France, South Korea
LATIN = {'Q96', 'Q155', 'Q414', 'Q739', 'Q298', 'Q419', 'Q717', 'Q736', 'Q750', 'Q733', 'Q77', 'Q241', 'Q786',
         'Q774', 'Q783', 'Q811', 'Q804', 'Q792', 'Q800'}
OCCUPATIONS = 'wd:Q177220 wd:Q2252262 wd:Q130857 wd:Q488205 wd:Q753110 wd:Q183945'  # singer, rapper, DJ, ...
LANGS = ['mul', 'en', 'fr', 'es', 'pt', 'ko', 'ja']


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
    result = get('https://query.wikidata.org/sparql', urllib.parse.urlencode({'query': query}).encode())
    return None if result is None else result['results']['bindings']


def api(**parameters):
    result = get('https://www.wikidata.org/w/api.php?' + urllib.parse.urlencode({**parameters, 'format': 'json'}))
    time.sleep(0.2)
    if result is None or 'error' in result:
        sys.exit(f"Wikidata API unavailable: {None if result is None else result['error']}")
    return result


def search(query, limit):
    """Entity ids matching the statements, the most linked first. Far lighter than SPARQL for big countries."""
    found = api(action='query', list='search', srsearch=query, srsort='incoming_links_desc', srlimit=limit, srprop='')
    return [row['title'] for row in found['query']['search']]


def candidates(country):
    people = '|'.join('P106=' + o.removeprefix('wd:') for o in OCCUPATIONS.split())
    groups = '|'.join('P31=' + t for t in ('Q215380', 'Q5741069', 'Q641066', 'Q216337'))
    return (search(f'haswbstatement:{people} haswbstatement:P27={country}', 500)
            + search(f'haswbstatement:{groups} haswbstatement:P495={country}', 200))


def main():
    countries = [row['c']['value'].rsplit('/', 1)[1] for row in sparql(
        'SELECT ?c WHERE { ?c wdt:P31 wd:Q3624078 . FILTER NOT EXISTS { ?c wdt:P576 ?end } }') or []]
    if len(countries) < 150:
        sys.exit('country list unavailable')
    per_country = {}
    for number, country in enumerate(sorted(set(countries)), 1):
        per_country[country] = candidates(country)
        print(number, '/', len(set(countries)), country, len(per_country[country]), flush=True)
    everyone = list(dict.fromkeys(i for found in per_country.values() for i in found))
    entities = {}
    for start in range(0, len(everyone), 50):
        data = api(action='wbgetentities', ids='|'.join(everyone[start:start + 50]),
                   props='labels|aliases|sitelinks', languages='|'.join(LANGS))
        entities.update(data.get('entities', {}))
    chosen = []
    for country, found in per_country.items():
        # "Best known": described by the most Wikipedia editions.
        ranked = sorted(dict.fromkeys(found), key=lambda i: -len(entities.get(i, {}).get('sitelinks', {})))
        chosen += ranked[:150 if country in BIG | LATIN else 50]
    lines = []
    for entity in (entities.get(i, {}) for i in dict.fromkeys(chosen)):
        labels = entity.get('labels', {})
        names = [labels[lang]['value'] for lang in LANGS if lang in labels]
        if not names:
            continue
        for lang in LANGS:
            names += [alias['value'] for alias in entity.get('aliases', {}).get(lang, [])[:6]]
        names = list(dict.fromkeys(n.replace('\t', ' ').replace('|', ' ') for n in names))
        lines.append(names[0] + '\t' + '|'.join(names[1:]))
    # Artists of the previous file are kept.
    path = 'app/src/main/assets/artists.tsv'
    if os.path.exists(path):
        known = {line.split('\t')[0].lower() for line in lines}
        with open(path, encoding='utf-8') as previous:
            lines += [line.rstrip('\n') for line in previous if line.split('\t')[0].lower() not in known]
    everything = {name.lower() for line in lines for name in line.replace('\t', '|').split('|')}
    missing = [n for n in ('Beyoncé', 'The Weeknd', 'Lil Nas X', 'Zara Larsson', 'Bad Bunny', 'Clean Bandit', 'XLOV')
               if n.lower() not in everything]
    print(f'::notice::{len(lines)} artists; check names still missing: {missing}')
    if len(lines) < 3000:
        sys.exit(f'only {len(lines)} artists: not saved')
    with open('app/src/main/assets/artists.tsv', 'w', encoding='utf-8') as output:
        output.write('\n'.join(sorted(lines, key=str.lower)) + '\n')
    print('saved', len(lines))


if __name__ == '__main__':
    main()
