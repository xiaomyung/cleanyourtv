package com.gathin.boothelper;

import android.service.notification.NotificationListenerService;

/**
 * Exists only because Android shows the list of media sessions (what plays, for the phone remote's Now Playing,
 * see NowPlaying) to an app that is an allowed notification listener and to no other. It reads no notification:
 * nothing here is overridden. The helper allows it to itself through the ADB shell ("cmd notification
 * allow_listener"), as it allows itself to see the app in front.
 */
public class MediaAccess extends NotificationListenerService {
}
