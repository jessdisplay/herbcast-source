import glob,re
want=re.compile(r'^(ABCNews\.au|ABCAustralia|DW\.de@English|France24\.fr@English|AlJazeera\.qa@English|NHKWorldJapan|EuronewsEnglish|AfricanewsEnglish|CNA\.|CNAInt|TRTWorld|CGTN\.cn@(English|SD)|CGTNDoc|Arirang|KBSWorld|TaiwanPlus|BloombergTV|BloombergOrig|CBSNews|NBCNews|SkyNews\.uk|UNTV|UNWeb|NASA|RedBullTV|tickerNews|C31|Channel44|WION|Weathernews|DeluxeMusic|Ausbiz|ABCNewsLive|LiveNOW|ScrippsNews|AccuWeather|Racingcom|ParlView|FashionTV\.|InsightTV|TVMonaco|i24NEWSEnglish|RTENews|GBNews|TalkTV|Reuters|FIFA|WorldPoker|OutdoorChannel|Tastemade|PeopleAreAwesome|FailArmy|ThePetCollective|Stingray|XITE|30AMusic|TraceU|Dust|RealMadrid|Olympic|TVNZ|WhakaataM|MaoriTV|ParliamentTV|RNZ)',re.I)
for f in sorted(glob.glob('*.m3u')):
    t=open(f,errors='ignore').read().split('\n')
    for i,l in enumerate(t):
        m=re.match(r'#EXTINF:-1 tvg-id="([^"]*)",(.*)',l)
        if m and want.match(m[1]):
            u=next((x for x in t[i+1:i+4] if x.startswith('http')),''); o='UA' if t[i+1].startswith('#EXTVLC') else ''
            print(m[1],'|',m[2],'|',u[:170],o)
