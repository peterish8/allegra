# allegramusic website: done (2027-01-01)

The production site is fixed. Preview deployments still cannot load music (see below).

- The spare, empty Vercel project `allegramusic` was deleted. The project `allegra` holds every
  address, `allegramusic.vercel.app` included.
- Production `SAAVN_API_URL` on `allegra` now names the song Worker; redeployed. Home and search
  answered 200, and a ranged play request answered 206.
- Preview still has the old `SAAVN_API_URL`, so preview deployments cannot load music.
- Website requests now count against the Worker's daily limit, together with the phone app's.
