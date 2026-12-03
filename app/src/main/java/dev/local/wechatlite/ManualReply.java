package dev.local.wechatlite;

import android.content.Context;

final class ManualReply {
    static void install(Context app, ClassLoader loader) throws Exception {
        WatchActions actions = new WatchActions(app, WatchHost.resolve(loader));
        actions.start();
        try {
            WatchSource.install(loader, actions);
        } catch (Exception | LinkageError error) {
            actions.stop();
            throw error;
        }
    }
    private ManualReply() {}
}
