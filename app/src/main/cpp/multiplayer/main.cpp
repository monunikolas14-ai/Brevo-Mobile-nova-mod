
#include <jni.h>
#include <android/log.h>
#include <ucontext.h>
#include <pthread.h>
#include <sys/time.h>
#include <signal.h>
#include <ctime>
#include <string>

#include "main.h"
#include "game/game.h"
#include "game/RW/RenderWare.h"
#include "net/netgame.h"
#include "chatwindow.h"
#include "playertags.h"
#include "keyboard.h"
#include "CSettings.h"
#include "java_systems/HUD.h"
#include "CLoader.h"
#include "crashlytics.h"

#include <netdb.h>
#include <netinet/in.h>
#include <arpa/inet.h>
#include "str_obfuscator.hpp"

uintptr_t g_libGTASA = 0;
uintptr_t g_libSAMP = 0;
char* g_pszStorage = nullptr;
char* g_pszRootStorage = nullptr;

#include "CLocalisation.h"
#include "java_systems/HUD.h"
#include "java_systems/Inventory.h"
#include "util/CStackTrace.h"

void CrashLog(const char* fmt, ...);
bool g_bIsTestMode = false;
CNetGame *pNetGame = nullptr;

CGUI *pGUI = nullptr;

void InstallSpecialHooks();
void InitRenderWareFunctions();
void ApplyInGamePatches();
void ApplyPatches_level0();

extern uint16_t g_usLastProcessedModelIndexAutomobile;
extern int g_iLastProcessedModelIndexAutoEnt;

extern int g_iLastProcessedSkinCollision;
extern int g_iLastProcessedEntityCollision;

extern char g_bufRenderQueueCommand[200];
extern uintptr_t g_dwRenderQueueOffset;
extern char lastFile[123];
extern int g_iLastRenderedObject;
extern int lastNvEvent;
extern CVector lastPos;
char g_iLastBlock[123];
char streamimgState[123];

void PrintBuildCrashInfo()
{
	std::time_t currentTime = std::time(nullptr);
	std::tm timeInfo{};
	localtime_r(&currentTime, &timeInfo);
	char timeText[64];
	std::strftime(timeText, sizeof(timeText), "%Y-%m-%d %H:%M:%S", &timeInfo);

	CrashLog("Crash time: %s", timeText);   // ENRP: was day/month(0-based)/years-since-1900
	CrashLog("Build times: %s %s. Type: %s", __TIME__, __DATE__, (VER_x32 ? "x32" : "x64"));
	CrashLog("Last processed auto and entity: %d %d", g_usLastProcessedModelIndexAutomobile, g_iLastProcessedModelIndexAutoEnt);
	CrashLog("Last processed skin and entity: %d %d", g_iLastProcessedSkinCollision, g_iLastProcessedEntityCollision);
	CrashLog("Last rendered object: %d", g_iLastRenderedObject);
	CrashLog("Last texture: %s", g_iLastBlock);
	CrashLog("Last file: %s", lastFile);
	CrashLog("Last pos: %.2f, %.2f, %.2f", lastPos.x, lastPos.y, lastPos.z);
	CrashLog("Last nvEvent: %d", lastNvEvent);
    CrashLog("%s", streamimgState);

//	CrashLog("libGTASA base address: 0x%X", g_libGTASA);
//	CrashLog("libsamp base address: 0x%X", g_libSAMP);
}

#include <sstream>
#include "vendor/bass/bass.h"
#include "util/CJavaWrapper.h"
#include "CDebugInfo.h"
#include "voice/Plugin.h"

void InitInMenu()
{
    CGame::Init();
    CGame::InitInMenu();

	pGUI = new CGUI();
	CKeyBoard::init();
	CPlayerTags::Init();
}

#include <unistd.h> // system api
#include <sys/mman.h>
#include <cassert> // assert()
#include <dlfcn.h> // dlopen


void InitInGame()
{
	static bool bGameInited = false;
	static bool bNetworkInited = false;
	if (!bGameInited)
	{
		CGame::InitInGame();
		CGame::SetMaxStats();

		Voice::CVoicePlugin::OnPluginLoad();
		Voice::CVoicePlugin::OnSampLoad();
		// voice
		Log("[dbg:samp:load] : module loading...");

		for (const auto& loadCallback : Samp::loadCallbacks) {
			if (loadCallback != nullptr) {
				loadCallback();
			}
		}

		Samp::loadStatus = true;

		// voice
		for (const auto& deviceInitCallback : CVoiceRender::deviceInitCallbacks) {
			if (deviceInitCallback != nullptr) {
				deviceInitCallback();
			}
		}

		Log("[dbg:samp:load] : module loaded");

		g_pJavaWrapper->hideLoadingScreen();

		CHUD::toggleServerLogo(true);
		bGameInited = true;

		return;
	}

	if (!bNetworkInited)
	{
        // ENDLESS: server chosen in the launcher is written to SAMP/settings.ini ([client] ip / port)
        const char* szHost = (CSettings::m_Settings.szIp[0] != '\0') ? CSettings::m_Settings.szIp : "185.207.8.45";   // ENDLESS default (normally written by the launcher)
        int iPort = (CSettings::m_Settings.port > 0) ? CSettings::m_Settings.port : 25130;
        pNetGame = new CNetGame(
                szHost,
                iPort,
                CSettings::m_Settings.szNickName,
                CSettings::m_Settings.szPassword
        );

		bNetworkInited = true;
		Log("InitInGame() end");
		return;
	}
}

#include "CDebugInfo.h"
#include "java_systems/SnapShotsWrapper.h"

void MainLoop()
{
	if(CGame::bIsGameExiting)return;

	InitInGame();

	if(pNetGame) pNetGame->Process();
}

struct sigaction act_old;
struct sigaction act1_old;
struct sigaction act2_old;
struct sigaction act3_old;


// ENRP: the crash info is written FIRST, then the previous handler (Android debuggerd / Crashlytics) runs.
// The old order called the previous handler first – that one usually ends the process, so crash_log.txt
// stayed empty. After the previous handler returns, the default action is restored so the process ends
// instead of hitting the same fault in a loop.
static const char* SignalName(int signum)
{
	switch (signum)
	{
		case SIGSEGV: return "SIGSEGV (invalid memory access)";
		case SIGABRT: return "SIGABRT (abort)";
		case SIGFPE:  return "SIGFPE (arithmetic error)";
		case SIGBUS:  return "SIGBUS (bus error / bad file mapping)";
		default:      return "signal";
	}
}

static void HandleCrashSignal(int signum, siginfo_t* info, void* contextPtr, struct sigaction& old)
{
	static volatile sig_atomic_t inHandler = 0;
	if (!inHandler)
	{
		inHandler = 1;
		auto context = (ucontext_t*)contextPtr;

		CrashLog(" ");
		CrashLog("================ GAME CRASH ================");
		PrintBuildCrashInfo();
		CrashLog("%s | code: %d | fault address: %p", SignalName(signum), info ? info->si_code : 0, info ? info->si_addr : nullptr);
		if (context)
		{
			PRINT_CRASH_STATES(context);
		}
		CStackTrace::printBacktrace();
		CrashLog("============================================");
	}

	if (old.sa_flags & SA_SIGINFO)
	{
		if (old.sa_sigaction) old.sa_sigaction(signum, info, contextPtr);
	}
	else if (old.sa_handler != SIG_DFL && old.sa_handler != SIG_IGN && old.sa_handler != nullptr)
	{
		old.sa_handler(signum);
	}

	signal(signum, SIG_DFL);
}

void handler(int signum, siginfo_t *info, void* contextPtr)  { HandleCrashSignal(signum, info, contextPtr, act_old);  }
void handler1(int signum, siginfo_t* info, void* contextPtr) { HandleCrashSignal(signum, info, contextPtr, act1_old); }
void handler2(int signum, siginfo_t* info, void* contextPtr) { HandleCrashSignal(signum, info, contextPtr, act2_old); }
void handler3(int signum, siginfo_t* info, void* contextPtr) { HandleCrashSignal(signum, info, contextPtr, act3_old); }

extern "C"
{
	JavaVM* javaVM = nullptr;
	JavaVM* alcGetJavaVM(void) {
		return javaVM;
	}
}

#include "CFPSFix.h"
#include "util/patch.h"
#include "CLoader.h"

CFPSFix g_fps;

extern "C"
JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved)
{
	javaVM = vm;

	g_libGTASA = CUtil::FindLib("libGTASA.so");

	if(g_libGTASA == 0)
	{
		Log("ERROR: libGTASA.so address not found!");
		return 0;
	}
	Log("libGTASA.so image base address: 0x%X", g_libGTASA);

	g_libSAMP = CUtil::FindLib("libmultiplayer.so");
	if(g_libSAMP == 0)
	{
		Log("ERROR: libsamp.so address not found!");
		return 0;
	}
	Log("libsamp.so image base address: 0x%X", g_libSAMP);

    // heat
    CRYPTEDSTRING(libstr, "libgvraudio.so");
    if(dlopen(libstr.decode().c_str(), RTLD_LAZY))
    {
        Log("Poshel nahui");
        exit(0);
    }

    CRYPTEDSTRING(testtest1111, "libradio.so");
    if(dlopen(testtest1111.decode().c_str(), RTLD_LAZY))
    {
        exit(0);
    }

	CLoader::initJavaClasses(vm);

	CHook::InitHookStuff();

	InstallSpecialHooks();
	InitRenderWareFunctions();

	ApplyPatches_level0();

	CLoader::loadBassLib();

	struct sigaction act{};
	act.sa_sigaction = handler;
	sigemptyset(&act.sa_mask);
	act.sa_flags = SA_SIGINFO;
	sigaction(SIGSEGV, &act, &act_old);

	struct sigaction act1{};
	act1.sa_sigaction = handler1;
	sigemptyset(&act1.sa_mask);
	act1.sa_flags = SA_SIGINFO;
	sigaction(SIGABRT, &act1, &act1_old);

	struct sigaction act2{};
	act2.sa_sigaction = handler2;
	sigemptyset(&act2.sa_mask);
	act2.sa_flags = SA_SIGINFO;
	sigaction(SIGFPE, &act2, &act2_old);

	struct sigaction act3{};
	act3.sa_sigaction = handler3;
	sigemptyset(&act3.sa_mask);
	act3.sa_flags = SA_SIGINFO;
	sigaction(SIGBUS, &act3, &act3_old);

	return JNI_VERSION_1_6;
}

void LogLong(const char* message)
{
    const size_t MAX_LOG_SIZE = 1000;
    size_t messageLength = strlen(message);

    for (size_t i = 0; i < messageLength; i += MAX_LOG_SIZE)
    {
        char buffer[MAX_LOG_SIZE + 1];
        size_t length = ((i + MAX_LOG_SIZE) < messageLength) ? MAX_LOG_SIZE : (messageLength - i);
        strncpy(buffer, &message[i], length);
        buffer[length] = '\0';
        __android_log_print(ANDROID_LOG_DEBUG, "tag", "%s", buffer);
    }
}

// ENRP: game log written to <game folder>/log.txt and crash_log.txt.
// The launcher (Settings -> Download log) packs these files into one report.
//  - one mutex for log.txt (Log() is called from several threads)
//  - the file path has its own buffer (the old code wrote the path into the message buffer,
//    so the first line of every session was replaced by the file name)
//  - lines logged before the game storage path is known are kept in memory and written later
//  - falls back to the app's internal folder (g_pszRootStorage) when the game folder is not known yet
static pthread_mutex_t g_logMutex = PTHREAD_MUTEX_INITIALIZER;
static FILE* g_flLog = nullptr;
static FILE* g_flCrash = nullptr;
static std::string g_logPending;

// Normal logging waits for the game folder (lines are kept in memory until then). Only a crash that
// happens before the game folder is known falls back to the internal folder, so nothing is lost.
static const char* LogDir(bool allowFallback)
{
	if (g_pszStorage && g_pszStorage[0]) return g_pszStorage;
	if (allowFallback && g_pszRootStorage && g_pszRootStorage[0]) return g_pszRootStorage;
	return nullptr;
}

static FILE* OpenLogFile(const char* name, bool allowFallback)
{
	const char* dir = LogDir(allowFallback);
	if (!dir) return nullptr;
	char path[512];
	const size_t n = strlen(dir);
	snprintf(path, sizeof(path), "%s%s%s", dir, (n && dir[n - 1] == '/') ? "" : "/", name);
	return fopen(path, "ab");
}

static void LogTimestamp(char* out, size_t size)
{
	struct timeval tv{};
	gettimeofday(&tv, nullptr);
	struct tm t{};
	localtime_r(&tv.tv_sec, &t);
	snprintf(out, size, "%02d:%02d:%02d.%03d", t.tm_hour, t.tm_min, t.tm_sec, (int)(tv.tv_usec / 1000));
}

// caller holds g_logMutex
static void WriteLogLineLocked(const char* line, bool allowFallback)
{
#if USE_FILE_LOG
	char ts[16];
	LogTimestamp(ts, sizeof(ts));

	if (g_flLog == nullptr)
	{
		g_flLog = OpenLogFile("log.txt", allowFallback);
		if (g_flLog)
		{
			std::time_t now = std::time(nullptr);
			char date[64];
			std::strftime(date, sizeof(date), "%Y-%m-%d %H:%M:%S", std::localtime(&now));
			fprintf(g_flLog, "\n===== ENRP game session %s | build %s %s | %s =====\n",
					date, __DATE__, __TIME__, (VER_x32 ? "x32" : "x64"));
			if (!g_logPending.empty())
			{
				fputs(g_logPending.c_str(), g_flLog);
				g_logPending.clear();
				g_logPending.shrink_to_fit();
			}
		}
	}

	if (g_flLog)
	{
		fprintf(g_flLog, "[%s] %s\n", ts, line);
		fflush(g_flLog);
	}
	else if (g_logPending.size() < 64 * 1024)
	{
		g_logPending += "[";
		g_logPending += ts;
		g_logPending += "] ";
		g_logPending += line;
		g_logPending += "\n";
	}
#endif
}

void Log(const char *fmt, ...)
{
	char buffer[1024];

	va_list arg;
	va_start(arg, fmt);
	vsnprintf(buffer, sizeof(buffer), fmt, arg);
	va_end(arg);

	firebase::crashlytics::Log(buffer);
	__android_log_write(ANDROID_LOG_INFO, "AXL", buffer);

	pthread_mutex_lock(&g_logMutex);
	WriteLogLineLocked(buffer, false);
	pthread_mutex_unlock(&g_logMutex);
}

// Called from the signal handlers: never blocks on the log mutex (the crash may have happened while
// another thread held it). Each line goes to crash_log.txt AND to the end of log.txt.
void CrashLog(const char* fmt, ...)
{
	char buffer[1024];

	va_list arg;
	va_start(arg, fmt);
	vsnprintf(buffer, sizeof(buffer), fmt, arg);
	va_end(arg);

#ifdef NDEBUG
	firebase::crashlytics::Log(buffer);
#endif
	__android_log_write(ANDROID_LOG_FATAL, "AXL", buffer);

#if USE_FILE_LOG
	if (g_flCrash == nullptr)
	{
		g_flCrash = OpenLogFile("crash_log.txt", true);
	}
	if (g_flCrash)
	{
		fprintf(g_flCrash, "%s\n", buffer);
		fflush(g_flCrash);
	}

	if (pthread_mutex_trylock(&g_logMutex) == 0)
	{
		char line[1100];
		snprintf(line, sizeof(line), "CRASH | %s", buffer);
		WriteLogLineLocked(line, true);
		pthread_mutex_unlock(&g_logMutex);
	}
#endif
}

uint32_t GetTickCount()
{
    return CTimer::m_snTimeInMillisecondsNonClipped;
//	struct timeval tv;
//	gettimeofday(&tv, nullptr);
//	return (tv.tv_sec*1000+tv.tv_usec/1000);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_core_Samp_initSAMP(JNIEnv *env, jobject thiz, jfloat maxFps, jstring directory) {
    Log("Initializing SAMP..");

    const char *dirChars = env->GetStringUTFChars(directory, nullptr);
    if (g_pszRootStorage != nullptr) {
        delete[] g_pszRootStorage;
    }
    g_pszRootStorage = new char[strlen(dirChars) + 1];
    strcpy(g_pszRootStorage, dirChars);

    env->ReleaseStringUTFChars(directory, dirChars);

	CSettings::maxFps = (int)maxFps;
    g_pJavaWrapper = new CJavaWrapper(env, thiz);
}
extern bool ProcessLocalCommands(const char str[]);

extern "C"
JNIEXPORT void JNICALL
Java_com_enrp_game_core_Samp_00024Companion_sendCommand(JNIEnv *env, jobject clazz, jstring command) {
	const char *_command = env->GetStringUTFChars(command, nullptr);

	if(!ProcessLocalCommands(_command))
		pNetGame->SendChatCommand(_command);

	env->ReleaseStringUTFChars(command, _command);
}
