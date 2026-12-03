package dev.local.wechatlite;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;

/** JVM fixtures for phone-side watch reply; see check_watch_actions.py for platform doubles. */
public final class WatchActionsCheck {
    static final String WEAR = "android.wearable.EXTENSIONS";
    static int checks;
    static final class Scenario {
        final Context c = new Context();
        final WatchHost h = new WatchHost();
        final WatchActions bridge = new WatchActions(c,h);
        final int id = 414;
        final String tag = "tag";
        Scenario(){bridge.start();}
        Notification attach(Notification original, String peer) throws Exception {
            return bridge.attach(original,tag,id,peer,h.account);
        }
        void post(Notification n) {
            c.manager.active = new StatusBarNotification[]{new StatusBarNotification(
                    c.getPackageName(), android.os.Process.myUserHandle(), id, tag, n)};
        }
        Intent typed(Notification.Action a, String text) {
            Intent delivered = new Intent(a.actionIntent.base);
            Bundle values = new Bundle();
            values.putCharSequence(a.getRemoteInputs()[0].getResultKey(),text);
            RemoteInput.addResultsToIntent(a.getRemoteInputs(),delivered,values);
            return delivered;
        }
        void deliver(Intent i){c.registered.onReceive(c,i);}
    }

    static Notification.Action plain() {
        return new Notification.Action.Builder(null,"test",null).build();
    }
    static Notification.Action last(Notification n){return n.actions[n.actions.length-1];}
    static void check(boolean condition,String description) {
        if(!condition)throw new AssertionError(description);
        checks++;
    }

    static void cloneAndSend() throws Exception {
        Scenario s = new Scenario();
        check(s.c.registeredFlags==Context.RECEIVER_NOT_EXPORTED, "receiver registration");
        Notification original = new Notification();
        Object layout = new Object(); original.layout=layout;
        Notification.Action oldPhone=plain(), oldWear=plain();
        original.actions=new Notification.Action[]{oldPhone};
        Bundle wear=new Bundle();
        wear.putString("existing-hint","retain");
        wear.putParcelableArrayList("actions",new ArrayList<>(List.of(oldWear)));
        original.extras.putBundle(WEAR,wear);
        Notification published=s.attach(original,"peer-A");
        Notification.Action reply=last(published);
        check(original != published && original.actions.length==1, "original intact");
        check(published.layout==layout && published.actions.length==2 && published.actions[0]==oldPhone,
                "layout and preceding action retained");
        check("retain".equals(published.extras.getBundle(WEAR).getString("existing-hint")), "wear hints retained");
        check(new Notification.WearableExtender(original).getActions().equals(List.of(oldWear)),
                "original wear action list intact");
        check(new Notification.WearableExtender(published).getActions().equals(List.of(oldWear,reply)),
                "watch-specific list receives action");
        check(reply.getRemoteInputs().length==1 && reply.getRemoteInputs()[0].allowFreeForm && !reply.generated,
                "single free-form input");
        check(reply.getSemanticAction()==Notification.Action.SEMANTIC_ACTION_REPLY, "reply semantics");
        check(reply.actionIntent.flags==(PendingIntent.FLAG_ONE_SHOT|PendingIntent.FLAG_MUTABLE), "one-shot operation");
        check(s.c.getPackageName().equals(reply.actionIntent.base.getPackage()) &&
                (reply.actionIntent.base.flags & Intent.FLAG_RECEIVER_REGISTERED_ONLY)!=0, "package-scoped target");
        s.post(published);
        Intent i=s.typed(reply,"synthetic typed value");
        i.putExtra("targetWxId","wrong-peer").putExtra(reply.getRemoteInputs()[0].getResultKey(),"other value");
        s.deliver(i); s.deliver(i);
        check(s.h.calls==1 && "peer-A".equals(s.h.peer) && "synthetic typed value".equals(s.h.text),
                "typed result only, bound recipient, consume once");
    }

    static void eligibility() throws Exception {
        Scenario s=new Scenario();
        for(int flag:new int[]{Notification.FLAG_LOCAL_ONLY,Notification.FLAG_GROUP_SUMMARY,
                Notification.FLAG_FOREGROUND_SERVICE}){
            Notification original=new Notification(); original.flags=flag;
            check(s.attach(original,"A")==original,"unsupported notification flags");
        }
        Notification original=new Notification();
        check(s.bridge.attach(original,s.tag,s.id,"A",new Object())==original,"posting session mismatch");
        check(s.bridge.attach(original,s.tag,s.id,"A",null)==original,"absent session");
        Notification.Action existing = new Notification.Action.Builder(null,"native reply",null)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).build();
        original.actions=new Notification.Action[]{existing};
        check(s.attach(original,"A")==original,"native phone reply");
        original.actions=null;
        Bundle wear=new Bundle(); wear.putParcelableArrayList("actions",new ArrayList<>(List.of(existing)));
        original.extras.putBundle(WEAR,wear);
        check(s.attach(original,"A")==original,"native watch reply");
        Notification normal=s.attach(new Notification(),"A");
        check(normal.extras.getBundle(WEAR)==null,"no wear override when native bridge uses phone actions");
    }

    static void invalidInput() throws Exception {
        Scenario s=new Scenario();
        Notification n=s.attach(new Notification(),"A"); s.post(n);
        Notification.Action a=last(n);
        Intent extrasOnly=new Intent(a.actionIntent.base);
        extrasOnly.putExtra(a.getRemoteInputs()[0].getResultKey(),"injected");
        s.deliver(extrasOnly);
        Intent choice=s.typed(a,"preset");
        RemoteInput.setResultsSource(choice,RemoteInput.SOURCE_CHOICE);
        s.deliver(choice);
        Intent otherPackage=s.typed(a,"synthetic").setPackage("other");
        s.deliver(otherPackage);
        s.deliver(s.typed(a," "));
        s.deliver(s.typed(a,"x".repeat(4097)));
        check(s.h.calls==0,"ordinary extras, choice, wrong package, blank, oversized rejected");
    }

    static void staleAndOnce() throws Exception {
        Scenario s=new Scenario();
        Notification first=s.attach(new Notification(),"A");
        Notification next=s.attach(new Notification(),"B"); s.post(next);
        s.deliver(s.typed(last(first),"old"));
        check(s.h.calls==0,"old action after slot reuse");
        s.deliver(s.typed(last(next),"new"));
        check(s.h.calls==1 && "B".equals(s.h.peer),"new action targets replacement");
        first=s.attach(new Notification(),"A"); s.post(first); s.bridge.invalidate(s.tag,s.id);
        s.deliver(s.typed(last(first),"canceled")); check(s.h.calls==1,"cancellation hook");
        first=s.attach(new Notification(),"A");
        s.c.manager.active=new StatusBarNotification[0];
        s.deliver(s.typed(last(first),"dismissed")); check(s.h.calls==1,"system dismissal");
        first=s.attach(new Notification(),"A"); s.post(first); s.h.account=new Object();
        s.deliver(s.typed(last(first),"old account")); check(s.h.calls==1,"login switched");
        first=s.attach(new Notification(),"A"); s.post(first); s.h.failAfterAccept=true;
        Intent attempt=s.typed(last(first),"synthetic uncertain");
        s.deliver(attempt); s.deliver(attempt);
        check(s.h.calls==2,"host error after queue admission never retries");
        first=s.attach(new Notification(),"A"); s.post(first);
        s.bridge.clear(); s.deliver(s.typed(last(first),"stale"));
        check(s.h.calls==2,"in-memory tickets cleared");
        s.bridge.stop(); check(s.c.registered==null,"receiver unregistered");
    }

    static void sameMarkerAnotherOperation() throws Exception {
        Scenario s=new Scenario();
        Notification n=s.attach(new Notification(),"A");
        Notification.Action original=last(n);
        Intent test=s.typed(original,"synthetic value");
        PendingIntent impostor=PendingIntent.getBroadcast(s.c,99,new Intent(original.actionIntent.base),
                PendingIntent.FLAG_MUTABLE);
        n.actions=new Notification.Action[]{new Notification.Action.Builder(null,"copy",impostor)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY)
                .addExtras(original.getExtras()).build()};
        s.post(n); s.deliver(test);
        check(s.h.calls==0,"copied marker on another PendingIntent rejected");
    }

    public static void main(String[] args) throws Exception {
        cloneAndSend(); eligibility(); invalidInput(); staleAndOnce(); sameMarkerAnotherOperation();
        System.out.println("PASS: "+checks+" phone-side watch action checks (JVM platform doubles)");
    }
}
