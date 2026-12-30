"""python walks.py c1 [c2 ...]   records chapters of the app walk with tour.py.   python walks.py --names   lists them all as JSON.
A step is "what|seconds to keep after it|caption", see phone.py. Places given as numbers fit a 1080 x 2400 screen."""
import json, sys
WALKS = {
    'c1': [
        'kill:|0.2|', 'open:|2.6|Opens straight into your music', 'tap:Playlists|0.9|Songs and playlists on one shelf', 'tap:Songs|0.9|',
        'swipe:800,560,250,560,220|1|Or swipe the shelf', 'swipe:250,560,800,560,220|1|',
        'tap:Paper Lantern Sky (Acoustic)~Monsoon Ticket|1.6|The song’s cover flies to the player', 'xy:350,2090|2.6|The card grows into Now Playing',
        'swipe:850,700,200,700,180|1.8|Swipe the cover for the next song', 'look:|3.2|Covers that move, and light the room',
        'xy:540,700|1.2|Tap: the cover becomes a card', 'xy:540,700|1.2|', 'tap:Add to Liked songs|1|Like',
        'tap:Lyrics|4.5|The cover steps aside for the words', 'tap:Full screen lyrics|3|Full screen words', 'tap:Leave full screen|1.2|',
        'tap:Lyrics|1.2|', 'tap:Up next|1.4|Up next', 'tap:Shuffle|1.2|', 'tap:What plays next|1.2|Familiar, Discover, Autoplay', 'tap:Discover|1.6|',
        'back:|1|', 'tap:Sound and player tools|1.4|Sound and player', 'back:|1|', 'tap:Sleep timer|1.3|Sleep timer', 'back:|1|',
        'tap:More for|1.4|Everything about a song', 'back:|1|', 'swipe:540,900,540,2000,220|1.3|Pull down to put it away',
    ],
    'c2': [
        'open:|0.6|', 'tap:Stream|0.8|', 'swipe:540,1700,540,700,300|0.6|', 'swipe:540,1500,540,1100,300|0.8|',
        'tap:Anirudh Kest|1.9|The artist you touch becomes the page', 'tap:Follow|1|Follow', 'swipe:540,1700,540,900,250|0.8|', 'tap:2026|1.8|Album',
        'tap:Play|1.2|', 'back:|1.3|And back where it came from', 'back:|1.3|', 'tap:Search|1.2|Search', 'tap:Made for you|1.8|', 'back:|1.2|',
        'tap:Drive|1.8|Moods', 'back:|1.2|', 'xy:400,325|1.3|The field rises to type', 'text:pap|1.6|Answers while you type', 'text:er|1.2|',
        'del:3|1.2|Going back is instant', 'tap:Albums|1.2|', 'tap:All|0.8|', 'tap:Paper Lantern Sky|1.6|Play without leaving Search',
        'tap:Cancel|1.2|', 'tap:Library|1.4|Library, as covers', 'tap:Liked songs|1.7|Liked songs open from their cover', 'back:|1.2|',
        'tap:Show as a list|1.1|Or as a list', 'tap:Show as a grid|1.1|', 'swipe:900,1500,200,1500,160|1.2|Swipe between shelves',
        'swipe:900,1500,200,1500,160|1.2|', 'tap:The Quiet Meridian|1.6|', 'back:|1.1|', 'tap:Albums|0.9|', 'tap:Playlists|0.8|',
    ],
    'c3': [
        'open:|0.6|', 'tap:More|1.2|More', 'tap:Playlist|1.1|Make a playlist', 'text:night drive|0.8|', 'tap:Create|1.8|', 'back:|1.1|',
        'tap:Stream|0.8|', 'hold:Paper Lantern Sky|1.2|Hold a song for its menu', 'tap:Add to playlist|1.2|', 'tap:night drive|1.2|', 'back:|0.8|',
        'tap:Playlists|1.2|It shows up in Jump back in', 'tap:night drive|1.8|', 'back:|1.1|', 'tap:More|1|', 'tap:Luvs|3|Luvs',
        'swipe:540,1300,540,500,180|2.6|Swipe for the next one', 'tap:More|1|', 'tap:Music World Cup|1.4|Music World Cup', 'back:|1|', 'tap:More|0.9|',
        'tap:Blend|1.4|Blend', 'back:|1|', 'tap:More|0.9|', 'tap:LuvLink|1.4|LuvLink', 'back:|1|',
        'tap:Stream|1|The music comes back when you leave Luvs',
    ],
    'c4': [
        'open:|0.6|', 'tap:Stream|0.8|', 'tap:You and settings|1.6|Your side of the app', 'swipe:700,1200,60,1200,200|1|Swipe it away',
        'tap:You and settings|0.9|', 'tap:Listening stats|2|Listening stats', 'swipe:540,1700,540,700,300|1|', 'back:|1|', 'tap:You and settings|0.9|',
        'tap:Downloads|1.2|Downloads', 'back:|0.9|', 'tap:You and settings|0.9|', 'tap:Import from Spotify|1.2|Bring your music in', 'back:|0.9|',
        'tap:You and settings|0.9|', 'tap:Settings and privacy|1.6|Settings, in colour', 'swipe:200,640,980,640,900|1.6|Drag for newer music',
        'swipe:980,640,330,640,700|1.2|', 'tap:Playing|1.6|Each part opens where it stands', 'tap:Moving covers|1|', 'tap:Moving covers|0.8|',
        'tap:Playing|1|', 'tap:Find a setting|0.8|Search finds the real control', 'text:lyrics size|2|', 'back:|1|', 'back:|0.9|',
        'tap:You and settings|0.9|', 'tap:About LuvLyrics|1.3|About', 'back:|0.9|', 'tap:App updates|1.4|The mark opens your updates', 'back:|0.9|',
        'tap:You and settings|0.9|', 'tap:Devices|1.4|Devices live here now', 'back:|0.9|', 'tap:Search|0.9|', 'tap:Ask Allegra|1.6|Ask Allegra',
        'back:|1|', 'home:|1|', 'open:|1.6|Comes back where you left it',
    ],
    'c5': [
        'open:|0.6|', 'tap:Stream|0.8|', 'swipe:540,1700,540,900,300|0.6|', 'swipe:540,1700,540,1350,300|1.6|Lit by the song that is on',
        'tap:Open the shelf|2|The records room', 'swipe:540,1500,540,700,180|2.2|Flick through your covers', 'swipe:540,700,540,1300,300|1.6|',
        'tap:Take it out|3.2|Take one out', 'swipe:945,1240,715,1230,1200|3.6|Put the needle down and it plays',
        'swipe:715,1230,660,1215,700|2|Further in is further into the song', 'xy:350,2090|2|The page rides on the player', 'back:|1.6|',
        'tap:Back on the shelf|2|', 'back:|1.2|', 'tap:Stream|0.8|', 'tap:Stream|1|', 'swipe:540,600,540,1500,250|0.2|',
        'swipe:540,600,540,1500,250|3|Pull for fresh picks',
    ],
    'c7': [
        'open:|0.6|', 'tap:Stream|0.8|', 'tap:Calm|2.4|A mood opens like a hand of covers', 'swipe:540,1500,540,1100,300|0.9|',
        'swipe:540,1100,540,1500,300|1|', 'tap:Play|1.4|', 'xy:350,2065|1.8|', 'tap:Sound and player tools|1.2|',
        'tap:Click wheel|2|Switch on the click wheel', 'turn:170|1.4|Turn it to leaf through what plays next',
        'xy:540,1937|2.4|The middle plays the one in front', 'xy:540,1712|1.8|Up for the queue', 'back:|1.2|', 'xy:540,2165|2.2|Down for the words',
        'back:|1.2|', 'rot:1|2|Turn the phone: a window of covers', 'swipe:1700,540,900,540,160|1.8|', 'rot:0|1.8|', 'tap:Sound and player tools|1|',
        'tap:Click wheel|1.4|', 'back:|1|', 'swipe:540,900,540,2000,220|1.2|', 'tap:You and settings|0.9|',
        'tap:Listening stats|2.6|Your listening, in the colours of your top song', 'swipe:540,1700,540,700,300|1.2|', 'back:|1|',
    ],
}
# The emulator each chapter runs on. TRIES are other kinds, compared with the label "walk-try".
PHONE = {'api': 35, 'target': 'google_apis', 'cores': 4, 'gpu': 'swiftshader_indirect', 'skin': '720x1600'}
TRIES = {'a34': {'api': 34, 'target': 'default'}, 'a35': {'target': 'default'}, 'a34-3cores': {'api': 34, 'target': 'default', 'cores': 3}, 'a34-swangle': {'api': 34, 'target': 'default', 'gpu': 'swangle_indirect'},
         'a34-lavapipe': {'api': 34, 'target': 'default', 'gpu': 'lavapipe'}, 'a34-small': {'api': 34, 'target': 'default', 'skin': '540x1200'}, 'a33': {'api': 33, 'target': 'default'}, 'a35-small': {'skin': '540x1200', 'cores': 3}}
if __name__ == '__main__':
    if sys.argv[1:] == ['--names']: print(json.dumps(list(WALKS))); sys.exit()
    if sys.argv[1:2] == ['--phones']:
        print(json.dumps([{**PHONE, **t, 'name': n, 'chapter': 'c4'} for n, t in TRIES.items()] if sys.argv[2:] == ['walk-try'] else [{**PHONE, 'name': n, 'chapter': n} for n in WALKS])); sys.exit()
    import phone; from tour import tour
    phone.eye(); sys.exit(max([tour(name, WALKS[name]) for name in sys.argv[1:]]))
