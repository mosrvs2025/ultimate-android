# Watch updates

Ultimate+ carries the watch app and sends it over the watch link. Code: `ultimateplus/watch/WatchUpdater.kt`, `WatchUpdateCard.kt`, `wear/…/WatchUpdate.kt`, `UpdateActivity.kt`.

![Each step](screenshots/watch-update.png)

- When the watch has an older version, the phone says so once for each version, with *Update my watch* on the notice. The watch app shows *Update* at the top too.
- *Update it by itself* (off until you turn it on) sends new versions without asking, at most every six hours.
- It goes on when you leave the page. The watch reports how much has arrived.
- The first time, the watch asks to allow Ultimate+ to install apps. After that it carries on by itself.
- From watch app 1.17.0 on, Android 12 and later may replace it without another tap (`UPDATE_PACKAGES_WITHOUT_USER_ACTION`; Android decides, and only for an app replacing itself). Otherwise the watch shows *Install*, with a notification when its app isn't open: Android doesn't let a closed app open a screen, which is why this step used to be easy to miss.
- The new version tells the phone it is there; the old one is closed while it is replaced.

**The update to 1.17.0 itself still goes the old way:** keep Ultimate+ open on the watch, and tap Install there.
