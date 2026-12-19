#define DISCORDPP_IMPLEMENTATION
#include <discordpp.h>
#include <android/log.h>
#include <jni.h>
#include <memory>

namespace {
std::unique_ptr<discordpp::Client> client;
std::uint64_t generation;
int outcome;
bool socialActive;
uint64_t lobbyId;
std::string partySecret;
std::optional<discordpp::Activity> publicPresence;
bool privatePartyPublished;
void addParty(discordpp::Activity& a) {
    if (!lobbyId || partySecret.empty()) return;
    discordpp::ActivitySecrets secrets; secrets.SetJoin(partySecret); a.SetSecrets(secrets);
    discordpp::ActivityParty party; party.SetId(std::to_string(lobbyId));
    auto lobby=client->GetLobbyHandle(lobbyId);
    if(lobby) party.SetCurrentSize(static_cast<int>(lobby->LobbyMemberIds().size()));
    a.SetParty(party);
    a.SetSupportedPlatforms(discordpp::ActivityGamePlatforms::Android);
}
std::string value(JNIEnv* env, jstring s) {
    const char* bytes = env->GetStringUTFChars(s, nullptr);
    if (!bytes) return {};
    std::string result(bytes);
    env->ReleaseStringUTFChars(s, bytes);
    return result;
}
void button(discordpp::Activity& activity, const char* label, const std::string& url) {
    discordpp::ActivityButton button;
    button.SetLabel(label);
    button.SetUrl(url);
    activity.AddButton(button);
}
}

extern "C" JNIEXPORT void JNICALL
Java_space_drexclient_launcher_DiscordPresence_publish(JNIEnv* env, jclass, jstring details,
                                                      jlong start, jstring invite, jboolean playing, jstring ign) {
    if (!client) {
        client = std::make_unique<discordpp::Client>();
        client->SetApplicationId(1575432013152780359ULL);
    }
    discordpp::Activity activity;
    activity.SetType(discordpp::ActivityTypes::Playing);
    activity.SetName("DrexClient");
    activity.SetDetails(value(env, details));
    std::string username = value(env, ign);
    bool linkedGame = playing && socialActive && client->GetStatus() == discordpp::Client::Status::Ready
            && !username.empty();
    activity.SetState(linkedGame ? "Minecraft IGN: " + username :
                      playing ? "Playing on Android" : "Minecraft Java Launcher for Android");
    if (start) {
        discordpp::ActivityTimestamps timestamps;
        timestamps.SetStart(start);
        activity.SetTimestamps(timestamps);
    }
    discordpp::ActivityAssets assets;
    assets.SetLargeImage("https://cdn.discordapp.com/app-icons/1575432013152780359/8a7793a0804eb3451de116956996f950.png?size=1024");
    assets.SetLargeText("DrexClient");
    activity.SetAssets(assets);
    button(activity, "Download DrexClient", "https://drexclient.fun");
    button(activity, "Join Discord", value(env, invite));
    publicPresence = activity;
    addParty(activity);
    const auto request = ++generation;
    outcome = 0;
    client->UpdateRichPresence(std::move(activity), [request](discordpp::ClientResult result) {
        if (request != generation) return;
        outcome = result.Successful() ? 1 : -1;
        __android_log_print(outcome > 0 ? ANDROID_LOG_INFO : ANDROID_LOG_WARN,
                            "DrexPresence", "Discord presence result: %s", result.Successful() ? "accepted" : "failed");
    });
}

extern "C" JNIEXPORT jint JNICALL
Java_space_drexclient_launcher_DiscordPresence_pump(JNIEnv*, jclass) {
    discordpp::RunCallbacks();
    return outcome;
}

extern "C" JNIEXPORT void JNICALL
Java_space_drexclient_launcher_DiscordPresence_clear(JNIEnv*, jclass) {
    ++generation;
    publicPresence.reset();
    if (client) {
        client->ClearRichPresence();
        discordpp::RunCallbacks();
        if(!socialActive) client.reset();
    }
}

#include "discord_social.inc"
