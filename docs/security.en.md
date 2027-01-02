# Privacy and security

YuebanTV uses local settings, pairing state, selected directories, favorites and history. External runtimes may manage their own saves. Grant only the directories needed. Clearing app storage or uninstalling may erase local records.

Desktop export writes a JSON file to the location you select. It can contain tabs, the start page, pinned app positions, app identifiers, aliases and custom icons. It excludes accounts, permissions, pairing data, folders and usage history. Keep the file private. A cloud storage provider can sync it if you choose that destination. Yueban keeps a local copy of the previous layout so you can undo an import.

A paired phone can view and reorder favorite apps and adjust home positions. On Minimal it can also send app names and custom icons to the host over local HTTP. Device identifiers, names and button mappings for physical remotes stay on the host. You can disable or remove a saved profile. Game control labels are stored locally too.

The phone remote uses HTTP. A party able to observe traffic on the LAN may read pairing or session credentials and control the host. Use a trusted home network, avoid public or guest Wi-Fi, and do not forward the remote port. After suspected exposure, leave the untrusted network, revoke pairing on the host, confirm the old remote cannot reconnect and pair again.

Auto-hide stores the original system bar setting locally and changes it across apps. Restore the previous setting before you revoke authorization, clear storage or uninstall. HDMI matching may temporarily change display size and density. The optional cover extension checks local display, lock and task state. It keeps a reconnection summary locally for up to two minutes after the first HDMI disconnect. Repeated disconnects do not restart the timer.

Hongguo history is off by default. If enabled, accessibility can record recent titles, episodes and times locally. Separately authorized cover capture can process a playback window in memory. Manage these records in Yueban.

Update and installation code checks contact CNB. Weather queries contact Open-Meteo with the selected city or coordinates. Media servers and other services you configure can receive requests. Services may receive your IP address, request time and resource path. Android confirms installation. External apps and payment services apply their own privacy policies.

For security issues, ask the maintainer for private contact details. Keep directory contents, pairing codes, tokens, saves, payment details and unredacted logs out of public issues.

PC streaming discovers computers on your local network, stores host and pairing details locally and sends input to the selected PC. Discovery may contact stun.moonlight-stream.org to determine your public IP address. Pair only with trusted computers.

[Full privacy notice in Chinese](隐私与安全.md)

The accessibility service identifies Douyin playback controls, comments and speed options on the phone. Hongguo ad skipping is off by default. When enabled, it uses on-screen text and controls to try a tap or swipe. Long-press Hongguo to turn it off. Yueban processes these windows locally and does not upload their contents.
