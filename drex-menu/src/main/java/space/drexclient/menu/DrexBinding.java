package space.drexclient.menu;

enum DrexBinding {
    SETTINGS("Drex settings","key",344,"Open the HUD editor and Drex Settings."),
    MAP("World map","mapKey",77,"Open the surface map for this dimension."),
    PLACES("Waypoint manager","placesKey",88,"Open the list to edit or delete saved places."),
    ADD("Add waypoint","placeKey",66,"Save a named marker at your current position."),
    EMOTE("Emotes","emoteKey",71,"Choose a player animation."),
    MODS("Mod manager","modsKey",72,"Open installed content and Browse."),
    HUB("Discord Hub","hubKey",297,"Open the Android social panel."),
    MUTE("Toggle microphone","muteKey",298,"Mute or unmute your active party call."),
    DEAF("Toggle deafen","deafKey",299,"Toggle listening and transmitting on the call."),
    TALK("Push-to-talk","talkKey",86,"Hold while the call is in push-to-talk mode."),
    FRIENDS("Discord friends","friendsKey",0,"Search friends and open a conversation."),
    MESSAGES("Discord messages","messagesKey",0,"Show your conversations."),
    INVITES("Game invitations","invitesKey",0,"Review incoming invitations."),
    PARTIES("Gaming parties","partyKey",0,"Create, join or leave a party."),
    VOICE("Voice chat","voiceKey",0,"Join voice after joining a party."),
    ACCEPT("Accept invitation","acceptKey",0,"Accept the oldest pending party invitation."),
    DECLINE("Dismiss invitation","declineKey",0,"Dismiss the oldest pending invitation."),
    VISIBLE("Waypoint visibility","visibleKey",0,"Toggle all waypoint labels."),
    GUIDE("DrexGuide","guideKey",0,"Open this guidebook.");
    final String title,key,help;final int initial;
    DrexBinding(String title,String key,int initial,String help){this.title=title;this.key=key;this.initial=initial;this.help=help;}
    static final DrexBinding[] all=values();
}
