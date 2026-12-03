package dev.local.wechatlite;

final class Incoming {
    static boolean matches(String eventPeer, long eventId, String rowPeer, long rowId,
                           long localId, int isSend) {
        return isSend == 0 && localId > 0 && eventId > 0 && eventId == rowId
                && eventPeer != null && !eventPeer.isEmpty() && eventPeer.equals(rowPeer);
    }
    private Incoming() {}
}
