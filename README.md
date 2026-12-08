# itu's bot (android)

Android port of the itu's bot / nixieda's [secret-shop-helper](https://github.com/nixieda/secret-shop-helper) (MIT).
A small floating cat panel that sits on top of Epic Seven, refreshes the Secret Shop and buys
Covenant Bookmarks and Mystic Medals (Friendship Points optional).

## Get the APK (no building on the phone)
1. Make a GitHub repo and push this folder (or upload it from a PC).

   (or tag `v1.0` and grab `SecretShopCat.apk` from Releases). Open that link on the phone and install it.

## Use
1. Open the app, finish steps 1-3: allow *display over other apps*, turn on *Accessibility > itu's bot*, press **START THE CAT** and allow screen capture.
   (Android 13+ sideloaded apps: App info > ⋮ > *Allow restricted settings* first, then the accessibility switch works.)
2. Open Epic Seven in landscape, go to the Secret Shop.
3. On the floating cat: ⚙ to pick items and how many skystones to spend (type the number, 3 per refresh), then **START**. **STOP** or ✕ ends it.
   **LOOK** is a dry run: it tells you what it sees and saves an annotated picture (Android/data/com.secretshopcat/files/captures) without tapping.
   "–" shrinks the panel to a cat bubble; drag the title to move it.

## Notes
- Detection images and numbers come from the PC client at 1769x995. If LOOK says "Shop open: no" on a phone, try the
  "Game fills the whole screen" switch, and "Slow phone mode" if taps get missed.
- Unofficial; automating the game may break its rules. Use at your own risk. Epic Seven belongs to Smilegate.

## Links
- discord: https://discord.gg/EpUtBnFBbg
- youtube: https://www.youtube.com/@baloneybalobal

## v1.2
- language picker on first open (english, portugues, tieng viet, bahasa indonesia, filipino), changeable in the app
- discord popup after picking a language
- compact layout for narrow phones
- taps and swipes vary slightly in position

## v1.3
- 8 more languages: espanol, francais, deutsch, korean, japanese, chinese (simplified and traditional), thai
- language list is scrollable with a search box
- discord and youtube now sit in colored boxes

## v1.4
- 21 languages now (added italiano, nederlands, russian, polski, turkce, arabic, hindi, bahasa melayu)
- auto fit screen: works out by itself if the game is stretched over the whole screen
- optional stop goals (bookmarks / medals bought)
- all time totals on the main screen
- notification when a run finishes
- waits for the shop to come back instead of stopping when you leave the game for a bit
- the panel remembers where you left it
- copy debug info button for support
