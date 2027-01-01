"""Teaches Allegra's ear which words of a sentence are the song and which are only talk around it.

    python tools/voice/train.py        writes app/src/main/resources/ears.bin (about 8 kB) and says how well it hears

A linear tagger with two labels (talk, song) over hashed features, trained as an averaged perceptron. Everything it learns from
is made here: ways to ask, in English, Tanglish, Hinglish, Tamil and Hindi, around invented titles. Nobody's words are used.
voice/Named.kt reads the same features in the same way; NamedTest holds both to the same answers.
"""
import multiprocessing, pathlib, random, struct
BITS = 13; SIZE = 1 << BITS; OUT = pathlib.Path(__file__).resolve().parents[2] / 'app/src/main/resources/ears.bin'

def bucket(s):
    h = 2166136261
    for b in s.encode('utf8'): h = ((h ^ b) * 16777619) & 0xffffffff
    return (h ^ (h >> 15)) & (SIZE - 1)
def features(w, i):
    at = lambda k: w[k] if 0 <= k < len(w) else ('<' if k < 0 else '>')
    t = w[i]
    return [bucket(f) for f in ('b', 'w' + t, 'p' + at(i - 1), 'n' + at(i + 1), 'q' + at(i - 2), 'm' + at(i + 2), 'pw' + at(i - 1) + '|' + t, 'wn' + t + '|' + at(i + 1), 'pn' + at(i - 1) + '|' + at(i + 1), 'pp' + at(i - 2) + '|' + at(i - 1), 'nn' + at(i + 1) + '|' + at(i + 2),
                                'i%d' % min(i, 4), 'e%d' % min(len(w) - 1 - i, 4), 'l%d' % min(len(w), 6), 's' + t[-3:], 'a' + t[:3])]
def decode(w, score, turn):
    best = [(score[0][k] if k == 0 else score[0][k], [k]) for k in (0, 1)]
    for i in range(1, len(w)): best = [max(((best[j][0] + turn[j][k] + score[i][k], best[j][1] + [k]) for j in (0, 1)), key=lambda x: x[0]) for k in (0, 1)]
    return max(best, key=lambda x: x[0])[1]

# ---- titles and people: made of common title words, many of them also words people talk with ----
EN = 'love you me my your the of in night day light rain blue heart world girl boy baby dance fire home run time life star sky moon sun ocean paper glass summer winter sweet broken perfect shape bad good guy happy believer thunder shallow stay with someone like we are never let go again want it that way back to black hello from other side counting stars dark horse roar brutal deja vu vampire traitor cruel espresso please taste nonsense already over one name take on call maybe this is what makes beautiful all too well blank space anti hero karma song for music play stop next wake up die smile lose yourself find us sorry not today tonight forever young wild free road city lights drive slow fast hot cold crazy lonely alone together dream higher'.split()
TA = 'hukum kaavaalaa rowdy baby naan pizhai arabic kuthu vaathi coming kaadhal kadhal nenjukkul peidhidum munbe vaa anbe en uyire unnai kaanadhu neethane ennavale adiye vaseegara enna solla pogirai kannamma megham mazhai nila vennila poongatru aaluma doluma jimikki kammal thalapathy badass ordinary person pavazha malli monica chuttamalle usure manasilaayo hayyoda illuminati aasa kooda katchi sera oorum blood bindaas roddy theme rasagulla'.split()
HI = 'kesariya tum hi ho channa mereya raataan lambiyan apna bana le chaleya heeriye ve kamleya phir aur kya chahiye tera ban jaunga kabir singh ae dil hai mushkil gerua agar saath kal ho naa jaane na pehla nasha dil chahta mera joota saiyaara maan meri jaan tere vaaste jhoome pathaan besharam rang satranga arjan vailly pehle bhi main sajni o mahi husn jo tere sang'.split()
TN = 'ஹுக்கும் காதல் மழை நிலா அன்பே உயிரே கண்ணம்மா வெண்ணிலா முன்பே வா நான் பிழை ரௌடி பேபி வாத்தி கமிங் மேகம் பூங்காற்று'.split()
HN = 'केसरिया तुम ही हो चन्ना मेरेया दिल है मुश्किल पहला नशा चलेया हीरिये सजनी तेरे वास्ते अपना बना ले कल हो ना'.split()
PEOPLE = ['anirudh', 'anirudh ravichander', 'a r rahman', 'arijit singh', 'sid sriram', 'olivia rodrigo', 'sabrina carpenter', 'taylor swift', 'the weeknd', 'ed sheeran', 'billie eilish', 'deepthi suresh', 'shreya ghoshal', 'yuvan', 'yuvan shankar raja', 'harris jayaraj', 'ilaiyaraaja', 'g v prakash', 'pritam', 'atif aslam', 'sonu nigam', 'coldplay', 'imagine dragons', 'drake', 'bruno mars', 'dua lipa', 'spb', 'chinmayi', 'vijay', 'dhanush', 'santhosh narayanan', 'hip hop tamizha', 'badshah', 'ap dhillon', 'diljit dosanjh', 'karan aujla', 'adele', 'queen', 'one direction', 'bts']
FILMS = ['leo', 'jailer', 'vikram', 'coolie', 'beast', 'master', 'ponniyin selvan', 'brahmastra', 'jawan', 'aashiqui two', 'animal', 'kabir singh', 'vaaranam aayiram', 'minnale', 'devara', 'amaran']
# Titles that begin the way a request does. The hardest ones, so they are said out loud here.
TRAPS = ['i want it that way', 'i want you back', 'i want to hold your hand', 'i want to break free', 'i wanna be yours', 'i wanna dance with somebody', 'play that song', 'play with fire', 'stop this train', 'please please please', 'please dont go', 'give me love', 'give me everything', 'can you feel the love tonight', 'can we kiss forever', 'find my way', 'find me', 'show me love', 'let me love you', 'let me down slowly', 'this is what you came for', 'this love', 'that thing', 'the one that got away', 'someone like you', 'just the way you are', 'do i wanna know', 'do you want to know a secret', 'song for you', 'our song', 'your song', 'my song', 'love me like you do', 'what do you mean', 'what makes you beautiful', 'where are you now', 'who are you', 'have you ever seen the rain', 'could you be loved', 'would you go with me', 'hear me now', 'listen', 'the search', 'put your records on', 'start me up', 'i like it', 'i like me better', 'i need you', 'need you now', 'need to know', 'call me maybe', 'tell me why', 'tell me you love me', 'one more time', 'sunflower', 'enna solla pogirai', 'naan pizhai', 'naan un', 'enakku romba pidikkum', 'tum hi ho', 'mujhe pyaar hua', 'main tera', 'yeh dil', 'yeh ishq hai', 'ek ladki ko dekha', 'kuch kuch hota hai', 'kuch to hai']

# ---- the talk. S is a song, A who sings it, F a film ----
ASK = '''S|S|S|S by A|S A|A S|S from F|play S|play S by A|play S from F|play me S|play the song S|play the song called S|play a song called S by A|play that song S|play this song S|play S song|play S please|please play S|please play S for me|can you play S|can you play S by A|can you please play S for me|could you play S for me|could you please put on S
i want S|i want S by A|i want S song|i want the song S|i want this song S|i want this song called S|i want that song S by A|i want that song called S|i want you to play S|i want to hear S|i want to hear S by A|i want to listen to S|i want to listen to the song S|i want to listen to S now|i want to play S|i want to find S|i wanna hear S|i wanna listen to S by A|i would like to hear S|i would like to listen to S by A|id like to hear S|i need S|i need the song S|i need this song S by A|im looking for S|im looking for a song called S|i am looking for the song S by A|i am searching for S|i am in the mood for S|i feel like listening to S|i feel like hearing S by A
give me S|give me S by A|give me the song S|give me that song S|get me S|get me the song S by A|let me hear S|let me listen to S|lets hear S|lets play S|lets listen to S by A|let us play S|start S|start playing S|put on S|put on S by A|put S on|put S|turn on S|throw on S|hit S|find S|find me S|find me the song S by A|find the song called S|find a song called S|search S|search for S|search the song S|search for a song called S by A|look for S|look up S|look up the song S|show me S|show me the song S|show me songs called S|do you have S|do you have the song S by A|do you know S|do you know the song S|have you got S|is there a song called S|is S there|theres a song called S|there is this song called S|there is a song S by A i want it|its called S|its called S by A|it is called S|the song is called S|the song is S|the song name is S|the name of the song is S|song name is S|the name is S|the song S|song S|a song called S|that song S|that song called S by A|the one called S|the one by A called S|the A song S|the A song called S|S the song by A|S that song by A|S i want this song|S i want that song|S i want to hear it|S i want it|S play it|S play this|S play this song|S play that song|S play the song|S please play it|S can you play it|S is the song i want|S is what i want to hear|S the one by A|S sung by A|S performed by A|S from the movie F|S from the film F|play S from the movie F|the song S from the movie F|i want S from the movie F|i want this song S from F|play the F song S|okay play S|ok so play S|so i want S|so i want to listen to S|um play S|uh i want S|hmm S|well play S|yeah play S|no play S|no i want S|no i said S|i said S|i said play S|i meant S|not that one play S|no no S|actually play S|actually i want S by A|now play S|then play S|just play S|just play me S by A|quickly play S|again play S|play S now|play S right now|play S for me|play S for me please|play S once|play S one time|play S again|play S loud|hey play S|bro play S|play S bro|play S da|dude play S|buddy can you play S|hello play S|my favourite song S|play my favourite song S|i love the song S play it|i love S play it|remember that song S|you know that song S by A|you know the song S|what about S|how about S|how about the song S by A|maybe S|i think it is S|i think its called S|i think the song is S by A|it goes like S|it goes S|the song that goes S|the one that goes S|the song that goes like S|play the song that goes S|the lyrics are S|a song with the words S|something called S|play something called S|play anything called S|a track called S|the track S|play the track S by A|play the tune S
S podu|S A podu|S paattu podu|S pattu podu|S paatu podu da|S podunga|S podu da|S poda|S vai|S play pannu|S play pannunga|S paattu play pannu|S song podu|S song podu da|S song play pannu|S kekanum|S ketkanum|S paattu kekanum|S song kekanum|enakku S venum|enakku S paattu venum|enakku S song venum|enakku S podu|enakku antha S paattu venum|enaku S kekanum|antha S paattu podu|andha S song podu|indha S paattu podu|naan S kekanum|naan S paattu kekanum|S nu oru paattu|S nu oru paattu podu|S nu oru song irukku|S nu oru song irukku podu|S oda paattu|S venum|S paattu venum|S song venum|oru S podu|konjam S podu|A oda S podu|A voda S paattu podu|A paadina S|A paadina S podu|F padathula S|F padathula irundhu S podu|F la irundhu S podu|F la S paattu podu|S irukka|S paattu irukka|S theriyuma|S thedu|S paattu thedu|S kandupidi
S bajao|S gaana bajao|S gana bajao|S bajao na|S baja do|S chalao|S chala do|S gaana chalao|S lagao|S laga do|S gaana lagao|S lagao na yaar|S sunao|S suna do|S sunna hai|S song bajao|S song chalao|S song lagao|mujhe S sunna hai|mujhe S sunao|mujhe S chahiye|mujhe S gaana chahiye|mujhe S wala gaana chahiye|mujhe S song sunna hai|mujhe wo S gaana sunna hai|wo S gaana bajao|woh S wala gaana lagao|S wala gaana|S wala gaana bajao|S naam ka gaana|S naam ka gaana bajao|ek gaana hai S|ek gaana hai S wo bajao|A ka S|A ka S bajao|A ka S gaana lagao|A ka gaana S|F ka S|F ka S gaana bajao|F movie ka S|F film ka S bajao|zara S bajao|zara S lagao|yaar S bajao|bhai S laga|S dhoondo|S dhundo|S gaana dhoondo|S hai kya|mere liye S bajao|main S sunna chahta hoon|main S sunna chahti hoon
S போடு|S பாட்டு போடு|S போடுங்க|S பாடல் போடு|எனக்கு S வேணும்|எனக்கு S பாட்டு வேணும்|எனக்கு S பாட்டு கேக்கணும்|S கேக்கணும்|S கேட்கணும்|அந்த S பாட்டு போடு|இந்த S பாட்டு போடு|S பாட்டு தேடு|S தேடு|S வை|S பாட்டு வை
S बजाओ|S गाना बजाओ|S चलाओ|S गाना चलाओ|S लगाओ|S गाना लगाओ|S सुनाओ|मुझे S सुनना है|मुझे S गाना सुनना है|मुझे S चाहिए|मुझे S गाना चाहिए|वो S वाला गाना बजाओ|S वाला गाना|S ढूंढो|एक गाना है S'''
ASK = [a for line in ASK.split('\n') for a in line.split('|') if a.strip()]
NATIVE = {'ta': [a for a in ASK if any('\u0b80' <= c <= '\u0bff' for c in a)], 'hi': [a for a in ASK if any('\u0900' <= c <= '\u097f' for c in a)]}; PLAIN = [a for a in ASK if a not in NATIVE['ta'] + NATIVE['hi']]
# Nothing is named in these. All of it is talk.
EMPTY = 'i want this song|i want that song|i want a song|i want the song|i want to hear a song|i want to listen to this song|i want to listen to something|i want to hear this|play this song|play that song|play the song|play a song|play it|play this|play something|play some music|play me a song|play me something|give me a song|give me that song|find me a song|find this song|find that song|find a song|search a song|search this song|can you play a song|can you play this song|can you play that song for me|please play the song|the song|this song|that song|a song|song please|i need a song|i need this song|i want to play a song|i want to find a song|show me the song|let me hear a song|put on a song|put on something|put a song on|oru paattu podu|oru song podu|indha paattu podu|antha paattu podu|enakku oru paattu venum|enakku indha paattu venum|enakku antha song venum|paattu podu|song podu|ek gaana bajao|gaana bajao|yeh gaana bajao|wo gaana bajao|mujhe yeh gaana chahiye|mujhe ek gaana sunna hai|mujhe gaana sunna hai|kuch bajao|koi gaana lagao|எனக்கு இந்த பாட்டு வேணும்|ஒரு பாட்டு போடு|இந்த பாட்டு போடு|मुझे यह गाना चाहिए|एक गाना बजाओ|कोई गाना लगाओ'.split('|')

def title(r):
    if r.random() < .12: return r.choice(TRAPS).split()
    words = r.choices([EN, TA, HI], [5, 4, 3])[0]; return r.sample(words, r.choices([1, 2, 3, 4, 5], [30, 34, 20, 10, 6])[0])
def odd(r, w):
    """A word the recogniser got wrong is still a word of the song."""
    if len(w) < 4 or r.random() > .12: return w
    k = r.randrange(1, len(w) - 1); return r.choice([w[:k] + w[k + 1:], w[:k] + w[k] + w[k:], w[:k] + r.choice('aeiouhtdnr') + w[k + 1:]])
# Said before and after a request without meaning anything. Never around a bare title, where they could be a part of it.
BEFORE = 'hey|hi|hello|ok|okay|okay so|so|um|uh|bro|hey bro|yo|dude|please|hey please|can you|could you|hey can you|can you please|would you|will you|actually|well|yeah|no|hey allegra|listen|macha|dei|yaar|bhai|arre|suno|konjam|zara'.split('|')
AFTER = 'please|now|right now|bro|for me|for me please|da|dude|okay|thanks|thank you|na|yaar|once|quickly|if you can|will you|macha|di|pa'.split('|')
SAME = {'song': ['song', 'song', 'song', 'track', 'one song', 'music', 'number'], 'play': ['play', 'play', 'play', 'start', 'put on', 'run'], 'want': ['want', 'want', 'need', 'wanna hear', 'would like', 'would love'], 'called': ['called', 'named', 'titled', 'known as'], 'find': ['find', 'get', 'search', 'look for']}
def loose(r, ask):
    """The same request in slightly other words."""
    if ask in ('S', 'S A', 'A S', 'S by A'): return ask.split()
    w = [x for t in ask.split() for x in (r.choice(SAME[t]).split() if t in SAME and r.random() < .35 else [t])]
    if r.random() < .3: w = r.choice(BEFORE).split() + w
    if r.random() < .2: w = w + r.choice(AFTER).split()
    return w
def said(r, asks):
    if r.random() < .08: w = loose(r, r.choice(EMPTY)); return w, [0] * len(w)
    kind = r.random(); own = TN if kind < .06 else HN if kind < .12 else None; pool = [a for a in (NATIVE['ta'] if own is TN else NATIVE['hi']) if a in asks] if own else [a for a in PLAIN if a in asks]
    w, y = [], []
    ask = r.choice(pool or PLAIN)
    for t in (ask.split() if own else loose(r, ask)):
        inside = (r.sample(own, r.randint(1, 3)) if own else [odd(r, x) for x in title(r)]) if t == 'S' else r.choice(PEOPLE).split() if t == 'A' else r.choice(FILMS).split() if t == 'F' else None
        if inside is None: w.append(t); y.append(0)
        else: w += inside; y += [1] * len(inside)
    return w, y

def learn(job):
    ways, n, rounds, seed = job; r = random.Random(seed)
    data = [(w, y, [features(w, i) for i in range(len(w))]) for w, y in (said(r, ways) for _ in range(n))]; weight = [0.0] * SIZE; total = [0.0] * SIZE; turn = [[0.0, 0.0], [0.0, 0.0]]; tturn = [[0.0, 0.0], [0.0, 0.0]]; step = 1
    for _ in range(rounds):
        r.shuffle(data)
        for w, y, f in data:
            got = decode(w, [(0.0, sum(weight[b] for b in x)) for x in f], turn)
            if got != y:
                for i, x in enumerate(f):
                    if got[i] != y[i]:
                        d = 1.0 if y[i] else -1.0
                        for b in x: weight[b] += d; total[b] += d * step
                    if i:
                        turn[y[i - 1]][y[i]] += 1; tturn[y[i - 1]][y[i]] += step; turn[got[i - 1]][got[i]] -= 1; tturn[got[i - 1]][got[i]] -= step
            step += 1
    w, t = [a - b / step for a, b in zip(weight, total)], [[turn[j][k] - tturn[j][k] / step for k in (0, 1)] for j in (0, 1)]
    k = 127 / max(map(abs, w)); return [round(x * k) for x in w], [[round(x * k) for x in row] for row in t]

def main():
    r = random.Random(7); asks = ASK[:]; r.shuffle(asks); cut = len(asks) // 8; unseen, seen = set(asks[:cut]), set(asks[cut:])
    # One model to be tested on ways to ask that it never met, one from everything to be shipped. Side by side, as neither needs the other.
    with multiprocessing.Pool(2) as pool: half, whole = pool.map(learn, [(sorted(seen), 24000, 6, 7), (sorted(ASK), 32000, 7, 8)])
    def right(model, ways, n=4000):
        w8, t8 = model; ok = 0; bad = []
        for _ in range(n):
            w, y = said(r, ways); got = decode(w, [(0, sum(w8[b] for b in features(w, i))) for i in range(len(w))], t8); ok += got == y
            if got != y and len(bad) < 12: bad.append(' '.join(w) + '  ->  ' + ' '.join(t for t, g in zip(w, got) if g))
        return ok / n, bad
    print('whole sentences right, ways to ask it has met: %.3f' % right(half, seen)[0]); k, bad = right(half, unseen); print('ways to ask it has never met (%d): %.3f' % (len(unseen), k)); print('\n'.join('   ' + b for b in bad))
    w8, t8 = whole; print('shipped, all ways: %.3f' % right((w8, t8), set(ASK))[0])
    OUT.parent.mkdir(parents=True, exist_ok=True); OUT.write_bytes(struct.pack('>4h', *(max(-32768, min(32767, x)) for row in t8 for x in row)) + struct.pack('%db' % SIZE, *w8)); print(OUT.stat().st_size, 'bytes')
    for s in ['i want this song hukum', 'i want this song', 'i want it that way', 'hey can you find me that one song called brutal by olivia rodrigo', 'enakku antha kaavaalaa paattu venum', 'mujhe kesariya wala gaana sunna hai', 'dont stop me now', 'next to me', 'sad eyes', 'play kesariya by arijit singh', 'olivia rodrigo brutal', 'hukum podu', 'i want to listen to blinding lights from the weeknd', 'hukum i want this song']:
        w = s.split(); print('  ', s, ' ->', ' '.join(t for t, g in zip(w, decode(w, [(0, sum(w8[b] for b in features(w, i))) for i in range(len(w))], t8)) if g) or '(nothing named)')
if __name__ == '__main__': main()
