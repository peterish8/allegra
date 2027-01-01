# Next feature: friends

Status: **picked by the owner on 31 December 2026: ideas 1 (Moment), 2 (Knock) and 4 (Nearby), on the base.** Idea 3 (Blind tape) is not to be built.
Set without asking, easy to change: phone first, and people say they are 16 or over when they choose a name.

## How it is built (decided 31 December 2026)

- **Path:** the phone talks to Convex directly over the live connection, like LuvLink (`live/Live.kt`, `convex/liveUser.ts`). No Express route.
- **It must not break an app whose server does not have it yet.** Until the functions are deployed, the way in is hidden and nothing else changes.
- **Moment:** one at a time for each person; a new one puts the old one in the diary. One lyric line at most, the song and the second, never the whole lyrics.
- **Knock:** goes to a friend who is listening now and lets friends see it. It ends by itself after a minute. The person who knocks is never told "no".
- **Listening now:** one row for each person, written only when the song changes, gone after the song should have ended. Off until turned on.
- **Nearby:** Android's own Bluetooth, no new library and nothing for Google. The phone sends out a random token that lives a few minutes, never a name. The server says who it is only to a friend. That two phones were close is not stored.
- **No push messages in the first version:** there is no push service in this app, so a moment is seen when the app is opened, and a knock arrives while the app runs or plays.

## In one line

Your music gets a small circle of real friends: they see the one moment of a song you left for them today, can knock to listen with you, and make a blind mixtape with you.

## What was looked at

- The owner's pin (https://in.pinterest.com/pin/849139704786863257/), seven pictures of a redesign concept for Airbuds by @uix.vikram.
- Airbuds: friends see what you play without you posting anything. Reported 1.5 million people a day; the typical user has 12 to 15 followers. Small circles, not a public network. (https://businessinsider.com/airbuds-widget-app-alexis-ohanian-social-music-teens-gen-z-2025-11)
- Its founder: asking people to make something is "a lot of effort" for them; about 30 % do more than look. So every idea here takes one or two taps. (https://techcrunch.com/2025/09/17/airbuds-is-the-music-social-network-apple-and-spotify-wish-they-had-built)
- Instagram Notes: 60 characters, 24 hours, one at a time, only people who follow each other, no list of who looked. (https://blog.hootsuite.com/instagram-notes)
- Spotify, January 2026: live listening activity (off until you turn it on) and "Request to Jam". (https://newsroom.spotify.com/2026-01-07/listening-activity-request-to-jam-messages-updates)
- Music League: everyone answers a prompt with a song, nobody sees whose it is until the end. Loved, but slow, with votes and seasons. (https://next.musicleague.com/support/how-to-play)

### What to take from the pin, in our own look

| In the pin | Ours |
| --- | --- |
| Reactions sitting on the profile picture like stickers | Friends' reactions land on your cover, tilt, and stay for the day |
| A deck of cards for picture, lyrics and music | A note is one card out of a deck: a song, a lyric line, or a few words |
| A round row of emojis at the bottom, the middle one largest | The same wheel feel as our click wheel, with ticks |
| "Space", a page of tiles you arrange yourself | Your profile: four tiles, no more (later) |
| Blue and purple glow everywhere | True black. Light comes only from the cover |

## The base (needed first)

1. **Your name.** After Google sign-in you choose `@name` once: 3 to 20 letters, numbers, dots or underscores, unique whatever the capitals. Changing it is possible every 14 days. Settings, Profile. The email is never shown and nobody can be found by it.
2. **Your code.** A QR code in our record style with your cover glow, on your profile and in the share sheet. The scanner we already have reads it.
3. **Ask, then accept.** Scan or search the exact start of a name, tap Ask. Nothing is shared until the other person accepts. Then both are friends; there are no one-way followers and no public counts.
4. **Way out.** Remove, block and report from the first version. Blocking is silent and also hides you from search.
5. **Motion:** two covers slide towards each other, touch, and their two lights mix into one. The same small moment every time you gain a friend.

## Idea 1: Moment (the song note). Recommended first

Not "I like this song" but "**this second of it**".

- While a song plays, hold the lyric line you love (or tap Leave a moment). The app takes that line and the 15 seconds around it. Add up to 60 characters if you want. Two taps, done.
- At the top of Stream your friends stand as small records. A new moment makes that friend's record glow in the colour of its cover. Tap: the record drops onto the platter, the music starts at exactly that line and the words light up as they are sung.
- It lives for 24 hours. The ring around the record slowly runs out, then it goes to the owner's private Moments, a diary only they can see.
- Answers: an emoji that lands on the cover as a sticker, or a song back. A song back makes a tiny conversation in music. No typed chat in the first version: less to moderate, more to play.
- Why it is special: the others show a title. We have words with times, so we can share the feeling itself.
- **Motion:** the held line lifts off the lyrics, folds into the cover, and the cover flies up to your place at the top of Stream.

## Idea 2: Knock (listen together in one tap)

- If you turn it on, friends see that you are listening now: your record turns softly at the top of Stream. Off at first, and Ghost mode is one tap away.
- Tap a turning record, then Knock. Their phone shows two short pulses and your picture: "Roshini wants to listen with you", Let in or Later. Later is never told as a no.
- Let in opens a LuvLink room, which already exists and already keeps both phones in time.
- **Motion:** your record rolls in beside theirs, and both start turning at the same speed.

## Idea 3: Blind tape (the evening game)

- A tape for 3 to 8 friends. Each day it asks one thing: "A song that smells like rain", "The song you skip when people are around".
- Everyone puts one song in without seeing the others. You see only wrapped cassettes and how many are in.
- In the evening the tape opens and plays. For every song you guess who put it there. Then the wrapping comes off.
- The tape stays as a playlist you made together. No points table, no seasons. If someone misses a day, the tape still opens; no streak to lose.
- **Motion:** the wrapping paper tears towards your finger, the cover comes out, and the friend's picture snaps onto it like a stamp.

## Idea 4: Nearby (when friends are really beside you)

- Open Nearby and hold the phones close. A friend who has it open too appears as a light at the edge of the screen: "Arun is here. Jam?" Yes opens a LuvLink room in which one phone can be the speaker.
- It works only while the page is open on both phones and never runs in the background. Friends only. No map, no distance, no history, and no place is sent to the server.
- Between two people who are not friends yet, the QR code does this job better.
- Android asks for the "nearby devices" permission, and on older phones for location. If it is refused, Nearby cannot work, so the page then offers the code instead. (https://developers.google.com/nearby/connections/android/get-started) The website cannot do this.
- **Motion:** two halves of a light, one on each phone, that close into a ring when the phones come together.

## Recommendation

1. Base + **Moment**: a reason to open the app every day, and it is ours alone.
2. **Knock**: small step, because LuvLink is there.
3. **Blind tape**: the most fun, needs a few friends in the app first.
4. **Nearby**: lovely to show, used least often, needs two real phones to test.

## Addictive in a good way

- Come back because a friend left something, not because something is lost. No streaks, no "you missed", no counts of who looked.
- At most one notification a day for moments, one for a tape that opens; a knock comes at once. Each can be turned off by itself.
- Everything ends by itself after a day.

## Rules that must hold

- Friends-only is checked on the server for every read, not only hidden in the app.
- Name search needs three letters, returns at most ten people, is limited per person, and never returns an email.
- Limits for asking, knocking and moments, so nobody can be flooded.
- Deleting the account removes the name, friends, moments, tapes and reactions. The privacy policy and the policy version change before release.
- Decide the lowest age before release. Spotify keeps its version for people of 16 and over.
- Guests can look at the page and are asked to sign in when they want to add someone.

## What exists and what is new

| Exists | New |
| --- | --- |
| Google sign-in, `profiles.displayName` | `handles` (name, lower-case name, owner) |
| QR scanner and record-style codes | a code kind for people |
| LuvLink rooms, invites and shared playback | `friendships` (pair, state, asked by) and `blocks` |
| Lyrics with times | `moments` (owner, song, second, words, ends at) and `momentReactions` |
| `playerState` of the listener's own devices | a separate, coarse "listening now" row, written only on song change and only when turned on |
| Blend invites and pages for several people | `tapes`, `tapeSongs`, `tapeGuesses` |

Order of work: contract in `docs/api-contract.md`, then Convex tables and rules with tests (a stranger, a blocked person and a former friend must see nothing), then the phone, then the website. A "listening now" row is the one thing that can cost money when many people use it: one small row per person, no heartbeat.

## Questions for the owner

1. Which ideas: 1, 2, 3, 4? (Recommended: base + 1 + 2.)
2. Phone first, or phone and website together? (Recommended: phone first.)
3. Lowest age: 13 or 16?
