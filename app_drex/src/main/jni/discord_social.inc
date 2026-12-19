#include <deque>
#include <map>
#include <set>
#include <cstdlib>
namespace {
using namespace discordpp;
const uint64_t appId=1575432013152780359ULL;
using Row=std::vector<std::string>;
std::deque<Row> events;
std::map<uint64_t,ActivityInvite> invites;
std::optional<Call> call;
std::set<uint64_t> speaking;
std::map<uint64_t,std::string> friendGame;
std::string refreshCredential;
bool friendsReady=false, friendUpdateQueued=false;
bool restoring=false;
bool authorizing=false, joining=false, communications=false;
unsigned authGen=0;
unsigned sessionGen=0;
void event(Row r){if(events.size()>=2048)events.pop_front();events.push_back(std::move(r));}
void report(ClientResult r){event({"notice",r.Successful()?"Done":r.Error()});}
std::string username(uint64_t id){auto u=client->GetUser(id);return u?u->DisplayName():std::to_string(id);}
void party(std::string secret){
    if(lobbyId||joining||secret.empty()||secret.size()>128)return;
    joining=true;auto epoch=sessionGen;
    client->CreateOrJoinLobby(secret,[secret,epoch](ClientResult r,uint64_t id){
        if(epoch!=sessionGen)return;
        joining=false;if(!r.Successful()){report(r);return;}lobbyId=id;partySecret=secret;event({"party","Party joined"});
    });
}
void clearPrivateParty(){
    if(privatePartyPublished && !publicPresence && client)client->ClearRichPresence();
    privatePartyPublished=false;
}

void inviteToParty(uint64_t target){
    if(!target||!lobbyId||partySecret.empty())return;
    Activity activity=publicPresence.value_or(Activity{});
    if(!publicPresence){
        activity.SetType(ActivityTypes::Playing);
        activity.SetName("DrexClient");
        activity.SetDetails("In a DrexClient party");
    }
    addParty(activity);
    auto epoch=sessionGen;
    auto inviteLobby=lobbyId;
    client->UpdateRichPresence(std::move(activity),[target,epoch,inviteLobby](ClientResult result){
        if(epoch!=sessionGen||inviteLobby!=lobbyId)return;
        if(!result.Successful()){report(result);return;}
        privatePartyPublished=!publicPresence.has_value();
        client->SendActivityInvite(target,"Join my DrexClient party",[epoch](ClientResult sent){
            if(epoch==sessionGen)event({"notice",sent.Successful()?"Discord invite sent":sent.Error()});
        });
    });
}

void cancelAuthorization(){
    ++authGen;
    if(authorizing && !restoring && client)client->AbortAuthorize();
    authorizing=false;
    restoring=false;
}
void useToken(AuthorizationTokenType type, const std::string& access, std::string refresh, bool full, unsigned attempt){
    // A successful OAuth exchange may already have rotated the previous refresh token.
    if (!refresh.empty()) {
        refreshCredential = std::move(refresh);
        event({"saveSession", full ? "full" : "friends", refreshCredential});
    }
    client->UpdateToken(type,access,[full,attempt](ClientResult result){
        if(attempt!=authGen)return;
        authorizing=false;
        restoring=false;
        if(!result.Successful()){event({"notice","Discord session: "+result.Error()});return;}
        communications=full;
        if(client->GetStatus()==Client::Status::Disconnected)client->Connect();
    });
}

void restoreSocial(std::string refresh,bool full){
    if(authorizing || refresh.empty())return;
    authorizing=true;
    restoring=true;
    unsigned attempt=++authGen;
    client->RefreshToken(appId,refresh,[attempt,refresh,full](ClientResult result,
            std::string access,std::string replacement,AuthorizationTokenType type,int32_t,std::string){
        if(attempt!=authGen)return;
        if(!result.Successful()){
            authorizing=false;
            restoring=false;
            bool revoked=result.Type()==ErrorType::HTTPError &&
                    (int(result.Status())==401 || result.ResponseBody().find("invalid_grant")!=std::string::npos);
            if(revoked){refreshCredential.clear();event({"forgetSession"});}
            event({"notice",revoked?"Discord session expired. Sign in again.":"Could not reconnect to Discord. Try again."});
            return;
        }
        useToken(type,access,replacement.empty()?refresh:std::move(replacement),full,attempt);
    });
}

bool isFriend(RelationshipHandle rel){
    return rel.GameRelationshipType()==RelationshipType::Friend ||
           rel.DiscordRelationshipType()==RelationshipType::Friend;
}
std::string minecraftName(const std::optional<Activity>& activity){
    if(!activity || activity->ApplicationId().value_or(appId)!=appId ||
        activity->Type()!=ActivityTypes::Playing)return {};
    auto details=activity->Details().value_or("");
    auto state=activity->State().value_or("");
    const std::string prefix="Minecraft IGN: ";
    if(details.compare(0,18,"Playing Minecraft ")!=0 || state.compare(0,prefix.size(),prefix)!=0)return {};
    auto ign=state.substr(prefix.size());
    if(ign.empty()||ign.size()>16||ign.find_first_not_of("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_")!=std::string::npos)
        return {};
    return ign;
}
void collectFriends(){
    friendUpdateQueued=false;
    std::map<uint64_t,std::string> current;
    event({"clearFriends"});
    for(auto& rel:client->GetRelationships()){
        if(!isFriend(rel))continue;
        auto user=rel.User();
        if(!user)continue;
        uint64_t id=rel.Id();
        auto activity=user->GameActivity();
        auto ign=minecraftName(activity);
        auto old=friendGame.find(id);
        if(friendsReady && old!=friendGame.end() && old->second.empty() && !ign.empty())
            event({"online",std::to_string(id),user->DisplayName(),ign});
        current[id]=ign;
        event({"friend",std::to_string(id),user->DisplayName(),std::to_string(int(user->Status())),
               ign.empty()?"":"Minecraft · "+ign,user->Username()});
    }
    friendGame.swap(current);
    friendsReady=true;
    auto own=client->GetCurrentUserV2();
    if(own)event({"account",own->DisplayName(),own->Username()});
}

void connectSocial(bool full, const std::string& state){
    if(authorizing||client->GetStatus()!=Client::Status::Disconnected)return;
    authorizing=true;
    auto attempt=++authGen;
    auto verifier=client->CreateAuthorizationCodeVerifier();
    AuthorizationArgs args;
    args.SetClientId(appId);
    args.SetState(state);
    args.SetScopes(full ? Client::GetDefaultCommunicationScopes() : Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(verifier.Challenge());
    client->Authorize(args,[verifier,attempt,full](ClientResult r,std::string code,std::string redirect){
        if(attempt!=authGen)return;
        if(!r.Successful()){authorizing=false;event({"notice", "Discord approval: "+r.Error()});return;}
        client->GetToken(appId,code,verifier.Verifier(),redirect,[attempt,full](ClientResult result,std::string access,std::string refresh,AuthorizationTokenType type,int32_t,std::string){
            if(attempt!=authGen)return;
            if(!result.Successful()){authorizing=false;event({"notice","Discord token exchange: "+result.Error()});return;}
            useToken(type,access,std::move(refresh),full,attempt);
        });
    });
}
void callbacks(){
    client->SetStatusChangedCallback([](Client::Status status,Client::Error error,int32_t detail){
        if(!socialActive)return;
        if(status==Client::Status::Disconnected||status==Client::Status::Reconnecting){
            friendGame.clear();
            friendsReady=false;
            friendUpdateQueued=false;
        }
        if(status==Client::Status::Disconnected && int(error)!=0)
            event({"notice","Discord connection ended ("+std::to_string(int(error))+"/"+std::to_string(detail)+")"});
    });
    client->SetTokenExpirationCallback([]{
        if(socialActive&&!refreshCredential.empty())restoreSocial(refreshCredential,communications);
    });
    client->SetUserUpdatedCallback([](uint64_t id){
        if(socialActive && friendsReady && friendGame.count(id) && !friendUpdateQueued){
            friendUpdateQueued=true;
            event({"friendUpdate"});
        }
    });
    client->SetMessageCreatedCallback([](uint64_t id){
        if(!socialActive||!communications)return;
        auto m=client->GetMessageHandle(id);
        auto own=client->GetCurrentUserV2();
        if(!m||!own||m->AuthorId()==own->Id()||m->RecipientId()!=own->Id())return;
        event({"incoming",std::to_string(m->AuthorId()),username(m->AuthorId()),m->Content()});
    });
    client->SetActivityInviteCreatedCallback([](ActivityInvite i){
        if(!socialActive||!communications)return;
        invites.insert_or_assign(i.MessageId(),i);
        event({"invite",std::to_string(i.MessageId()),username(i.SenderId())});
    });
}
}
extern "C" JNIEXPORT void JNICALL Java_space_drexclient_launcher_game_DiscordSocial_command(JNIEnv* env,jclass,jint op,jlong target,jbyteArray input){
    using namespace discordpp;
    std::string s;
    if(input){s.resize(env->GetArrayLength(input));if(!s.empty())env->GetByteArrayRegion(input,0,s.size(),reinterpret_cast<jbyte*>(&s[0]));}
    if(op==0 || op==20 || op==22){
        if(!client){client=std::make_unique<Client>();client->SetApplicationId(appId);}
        if(!socialActive){socialActive=true;callbacks();}
        if(op==22)restoreSocial(s,target!=0);
        else if (!s.empty()) connectSocial(op==0, s);
        return;
    }
    if(op==21){cancelAuthorization();return;}
    if(op==99){cancelAuthorization();++sessionGen;events.clear();invites.clear();speaking.clear();friendGame.clear();friendsReady=false;friendUpdateQueued=false;clearPrivateParty();refreshCredential.clear();call.reset();partySecret.clear();lobbyId=0;joining=false;communications=false;
        bool wasActive=socialActive;socialActive=false;if(wasActive&&client)client->Disconnect();return;}
    if(!socialActive||!client||client->GetStatus()!=Client::Status::Ready)return;
    if(op==23){client->SetShowingChat(target!=0);return;}
    if(!communications && op!=1)return;
    switch(op){
    case 1:collectFriends();break;
    case 2:client->GetUserMessageSummaries([](ClientResult r,std::vector<UserMessageSummary> list){
        if(!r.Successful()){report(r);return;}event({"clearThreads"});for(auto& m:list)event({"thread",std::to_string(m.UserId()),username(m.UserId())});});break;
    case 3:client->GetUserMessagesWithLimit(target,40,[target](ClientResult r,std::vector<MessageHandle> list){
        if(!r.Successful()){report(r);return;}event({"history",std::to_string(target)});
        std::sort(list.begin(),list.end(),[](const auto& a,const auto& b){return a.Id()<b.Id();});
        for(auto& m:list)event({"line",std::to_string(target),username(m.AuthorId()),m.Content()});});break;
    case 4:if(!s.empty())client->SendUserMessage(target,s,[](ClientResult r,uint64_t){if(!r.Successful())report(r);else event({"sent"});});break;
    case 5:party(s);break;
    case 6:if(lobbyId&&!call)client->LeaveLobby(lobbyId,[](ClientResult r){if(r.Successful()){lobbyId=0;partySecret.clear();clearPrivateParty();event({"party","Left party"});}else report(r);});break;
    case 7:inviteToParty(target);break;
    case 8:{auto it=invites.find(target);if(it!=invites.end())client->AcceptActivityInvite(it->second,[target](ClientResult r,std::string secret){
        if(!r.Successful()){report(r);return;}invites.erase(target);event({"removeInvite",std::to_string(target)});party(secret);});break;}
    case 9:invites.erase(target);event({"removeInvite",std::to_string(target)});break;
    case 10:if(lobbyId&&!call){call=client->StartCall(lobbyId);call->SetSpeakingStatusChangedCallback([](uint64_t id,bool yes){if(yes)speaking.insert(id);else speaking.erase(id);});}break;
    case 11:if(call)client->EndCall(call->GetChannelId(),[]{call.reset();speaking.clear();});break;
    case 12:if(call)call->SetSelfMute(!call->GetSelfMute());break;
    case 13:if(call)call->SetSelfDeaf(!call->GetSelfDeaf());break;
    case 14:if(call)call->SetAudioMode(target?AudioModeType::MODE_PTT:AudioModeType::MODE_VAD);break;
    case 15:if(call)call->SetPTTActive(target!=0);break;
    case 16:if(call)call->SetParticipantVolume(target,std::max(0,std::min(200,std::atoi(s.c_str()))));break;
    case 17:if(call)client->SetNoiseCancellation(target!=0);break;
    case 19:if(lobbyId)event({"code",partySecret});break;
    case 18:{event({"members"});auto lobby=client->GetLobbyHandle(lobbyId);if(lobby)for(auto id:lobby->LobbyMemberIds())event({"member",std::to_string(id),username(id),speaking.count(id)?"Speaking":""});break;}
    }
}
extern "C" JNIEXPORT jint JNICALL Java_space_drexclient_launcher_game_DiscordSocial_state(JNIEnv*,jclass){
    return !socialActive||!client?-1:int(client->GetStatus())+(lobbyId?16:0)+(call?32:0)+(authorizing?64:0)+(communications?128:0)+(restoring?256:0);
}
// Each field crosses JNI as UTF-8 bytes so supplementary characters survive intact.
extern "C" JNIEXPORT jobjectArray JNICALL Java_space_drexclient_launcher_game_DiscordSocial_next(JNIEnv* env,jclass){
    if(events.empty())return nullptr;
    Row row=std::move(events.front());events.pop_front();
    auto out=env->NewObjectArray(row.size(),env->FindClass("[B"),nullptr);
    for(size_t n=0;n<row.size();n++){auto b=env->NewByteArray(row[n].size());env->SetByteArrayRegion(b,0,row[n].size(),reinterpret_cast<const jbyte*>(row[n].data()));env->SetObjectArrayElement(out,n,b);env->DeleteLocalRef(b);}return out;
}

extern "C" JNIEXPORT void JNICALL Java_space_drexclient_launcher_game_DiscordSocial_pump(JNIEnv*,jclass){discordpp::RunCallbacks();}
