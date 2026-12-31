# Group-member avatars in quick reply

The native notification avatar method in WeChat 8.0.76 (`qm.z.b`) reads the local avatar file and ignores its third argument. Passing a room ID there does not add support for nonfriends. The prior implementation called it synchronously while posting the notification and cached its result for the process lifetime. Sender extraction also preferred formatted notification text over the original message identity.

The fix prefers the original message sender, defers native avatar loading to a bounded background worker, and uses the member's existing `img_flag.reserved2` avatar URL when available. Downloads reuse the profile avatar downloader's origin, redirect, timeout, size and decode limits. Successful remote results are cached for five minutes with a 48-member bound. Missing images receive at most two delayed retries.

Only the matching member's Person icon in the current active notification for the same verified account and conversation is updated. A newer notification token in a message burst no longer discards earlier members' pending images. Dismissed conversations are not recreated; account changes invalidate pending results. Every retained member is scheduled, not just the newest sender. The update keeps actions, message content and media data, and uses only-alert-once. No notification background or SystemUI gesture changes are included.

Version member-group13 also tries the host's reserved1 URL if reserved2 is absent or unavailable, keeps the native result when storage or downloading fails, and reloads native placeholders on two bounded retries. Raw content sender extraction remains available when the message class does not expose field_fromUsername.

Identity regression cases cover a nickname that resembles a user ID, nonfriend/media messages, CRLF prefixes, room IDs and nongroup messages. Real delivery from the affected nonfriend member still needs on-device confirmation. If WeChat has neither the member identity nor a stored avatar URL, this patch cannot fabricate the missing information.
