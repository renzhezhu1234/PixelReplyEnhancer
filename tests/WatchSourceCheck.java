package dev.local.wechatlite;

import android.app.Notification;
import android.content.Intent;
import com.tencent.mm.booter.notification.NotificationItem;
import com.tencent.mm.storage.f9;
import com.tencent.mm.storage.g9;
import de.robv.android.xposed.XC_MethodHook;
import static de.robv.android.xposed.XposedBridge.installed;

public final class WatchSourceCheck {
    static final String PREFIX = "com.tencent.mm.booter.notification.";
    static final WatchActions actions = new WatchActions();
    static int tests;

    static void run(boolean light,String defect,boolean allowed) {
        String peer = "wxid_peer";
        Intent originalClick = new Intent();
        originalClick.values.put("Main_User",peer);
        originalClick.values.put("talkerCount",1);
        originalClick.values.put("Intro_Is_Muti_Talker",false);
        originalClick.values.put("nofification_type","new_msg_nofification");
        if (light) {
            originalClick.values.put("MainUI_User_Last_Msg_Type",1);
            originalClick.values.put("MainUI_FromFinderNotification",false);
        } else {
            originalClick.values.put("Chat_User",peer);
            originalClick.values.put("notification_msg_id",9L);
        }
        if (defect.startsWith("variant_")) originalClick.component.target="com.tencent.mm.ui.chatting.variants.ChattingMainUI";
        if (defect.equals("variant_unknown")) originalClick.component.target="com.tencent.mm.ui.chatting.variants.OtherUI";
        if (defect.equals("variant_foreign")) originalClick.component.pkg="dev.other";
        if (defect.equals("variant_wrong_peer")) originalClick.values.put("Chat_User","wxid_other");
        if (defect.equals("variant_wrong_id")) originalClick.values.put("notification_msg_id",17L);
        if (defect.equals("variant_count")) originalClick.values.put("talkerCount",2);
        if (defect.equals("variant_multi")) originalClick.values.put("Intro_Is_Muti_Talker",true);
        le5.k4 proto = new le5.k4();
        f9 event = new f9();
        g9.found = new f9();
        NotificationItem item = new NotificationItem();
        if (defect.equals("missing_row")) g9.found=null;
        if (defect.equals("outgoing")) g9.found.direction=1;
        if (defect.equals("db_server")) g9.found.id=37;
        if (defect.equals("db_type")) g9.found.type=10000;
        if (defect.equals("local_id")) event.local=22;
        if (defect.equals("envelope_from")) proto.e.text="wxid_someone_else";
        if (defect.equals("envelope_to")) proto.f.text="wxid_other_account";
        if (defect.equals("envelope_id")) proto.r=37;
        if (defect.equals("item_server")) item.i=37;
        if (defect.equals("item_peer")) item.h="wxid_other";
        if (defect.equals("count")) originalClick.values.put("talkerCount",2);
        if (defect.equals("multi")) originalClick.values.put("Intro_Is_Muti_Talker",true);
        if (defect.equals("chat")) originalClick.values.remove("Chat_User");
        if (defect.equals("finder")) originalClick.values.put("MainUI_FromFinderNotification",true);
        if (defect.equals("summary")) item.f.flags=Notification.FLAG_GROUP_SUMMARY;

        if (defect.equals("assigned") || defect.equals("unassigned")) item.d=-1;
        actions.account=new Object();
        XC_MethodHook source=installed.get(PREFIX+(light?"e0.f":"m0.a"));
        XC_MethodHook.MethodHookParam entered = light
                ? source.enter(9L,peer,null,null,null,null,proto)
                : source.enter(event,9L,false,false,null,1,peer,null,null,false);
        yn.z state = new yn.z();
        if (light && !defect.equals("no_intent")) {
            XC_MethodHook observer=installed.get("un.w.g");
            observer.enter(originalClick,"pureIntent");
            if (defect.equals("two_intents")) observer.enter(new Intent(),"pureIntent");
        } else if (!light) {
            state.c.a=originalClick;
        }
        XC_MethodHook publisher=installed.get(PREFIX+"e0.a");
        XC_MethodHook.MethodHookParam publishing=publisher.enter(item,state);
        if (defect.equals("account")) actions.account=new Object();
        if (defect.equals("assigned")) item.d=49;
        if (defect.equals("reassigned")) item.d=37;
        int previous=actions.count;
        XC_MethodHook notify=installed.get("android.app.NotificationManager.notify");
        Notification delivered=defect.equals("other_object")?new Notification():item.f;
        int slot=defect.equals("other_slot")?55:item.d;
        XC_MethodHook.MethodHookParam operation=notify.enter(null,slot,delivered);
        if ((actions.count==previous+1)!=allowed || (operation.args[2]!=delivered)!=allowed)
            throw new AssertionError((light?"LightPush":"main")+" "+defect);
        if (allowed && !peer.equals(actions.sentPeer)) throw new AssertionError("wrong peer");
        notify.leave(operation);
        publisher.leave(publishing);
        source.leave(entered);
        tests++;
    }

    public static void main(String[] args) throws Exception {
        WatchSource.install(WatchSourceCheck.class.getClassLoader(),actions);
        for (boolean light:new boolean[]{false,true}) {
            run(light,"none",true);
            run(light,"assigned",true);
            run(light,"unassigned",false);
            run(light,"reassigned",false);
            for (String bad:new String[]{"missing_row","outgoing","db_server","db_type","item_server","item_peer",
                    "count","multi","summary","other_object","other_slot","account"}) run(light,bad,false);
        }
        for (String bad:new String[]{"envelope_from","envelope_to","envelope_id","finder","no_intent","two_intents"})
            run(true,bad,false);
        run(false,"variant_single_chat",true);
        run(true,"variant_single_chat",false);
        for (String bad:new String[]{"variant_unknown","variant_foreign","variant_wrong_peer","variant_wrong_id",
                "variant_count","variant_multi"}) run(false,bad,false);
        run(false,"chat",false);
        run(false,"local_id",false);
        System.out.println("PASS: "+tests+" scenarios through the actual registered notification-source callbacks");
    }
}


