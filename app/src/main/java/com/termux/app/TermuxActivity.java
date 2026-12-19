package com.termux.app;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.view.ContextMenu;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.Toast;

import com.termux.R;
import com.termux.app.api.file.FileReceiverActivity;
import com.termux.app.terminal.TermuxActivityRootView;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.io.TermuxTerminalExtraKeys;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.data.IntentUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.data.DataUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.app.activities.HelpActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.termux.crash.TermuxCrashUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.app.terminal.TermuxSessionsListViewController;
import com.termux.app.terminal.io.TerminalToolbarViewPager;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.theme.TermuxThemeUtils;
import com.termux.shared.theme.NightMode;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.os.Handler;
import android.os.Looper;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.view.inputmethod.EditorInfo;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.util.Log;
import com.termux.app.adapters.ApiKeyAdapter;
import com.termux.app.adapters.ChatAdapter;
import com.termux.app.api.gemini.ApiKeyManager;
import com.termux.app.api.gemini.GeminiApiClient;
import com.termux.app.api.local.LocalAiApiClient;
import com.termux.app.api.openai.OpenAiApiClient;
import com.termux.app.models.ChatMessage;
import com.termux.app.storage.ChatHistoryStorage;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.viewpager.widget.ViewPager;

import java.util.Arrays;

/**
 * A terminal emulator activity.
 * <p/>
 * See
 * <ul>
 * <li>http://www.mongrel-phones.com.au/default/how_to_make_a_local_service_and_bind_to_it_in_android</li>
 * <li>https://code.google.com/p/android/issues/detail?id=6426</li>
 * </ul>
 * about memory leaks.
 */
public final class TermuxActivity extends AppCompatActivity implements ServiceConnection {

    /**
     * The connection to the {@link TermuxService}. Requested in {@link #onCreate(Bundle)} with a call to
     * {@link #bindService(Intent, ServiceConnection, int)}, and obtained and stored in
     * {@link #onServiceConnected(ComponentName, IBinder)}.
     */
    TermuxService mTermuxService;

    /**
     * The {@link TerminalView} shown in  {@link TermuxActivity} that displays the terminal.
     */
    TerminalView mTerminalView;

    /**
     *  The {@link TerminalViewClient} interface implementation to allow for communication between
     *  {@link TerminalView} and {@link TermuxActivity}.
     */
    TermuxTerminalViewClient mTermuxTerminalViewClient;

    /**
     *  The {@link TerminalSessionClient} interface implementation to allow for communication between
     *  {@link TerminalSession} and {@link TermuxActivity}.
     */
    TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Termux app shared preferences manager.
     */
    private TermuxAppSharedPreferences mPreferences;

    /**
     * Termux app SharedProperties loaded from termux.properties
     */
    private TermuxAppSharedProperties mProperties;

    /**
     * The root view of the {@link TermuxActivity}.
     */
    TermuxActivityRootView mTermuxActivityRootView;

    /**
     * The space at the bottom of {@link @mTermuxActivityRootView} of the {@link TermuxActivity}.
     */
    View mTermuxActivityBottomSpaceView;

    /**
     * The terminal extra keys view.
     */
    ExtraKeysView mExtraKeysView;

    /**
     * The client for the {@link #mExtraKeysView}.
     */
    TermuxTerminalExtraKeys mTermuxTerminalExtraKeys;

    /**
     * The termux sessions list controller.
     */
    TermuxSessionsListViewController mTermuxSessionListViewController;

    // Gemini Chat & Live Terminal Shell UI Components
    private RecyclerView mRvChatMessages;
    private ChatAdapter mChatAdapter;
    private EditText mEtChatInput;
    private ImageButton mBtnSendChat;
    private ImageButton mBtnApiKey;
    private ImageButton mBtnClearChat;

    private CardView mCardFloatingTerminal;
    private ImageButton mBtnTerminalMaximize;
    private ImageButton mBtnTerminalMinimize;
    private ImageButton mBtnTerminalClose;

    private EditText mEtShellInput;
    private ImageButton mBtnSendShell;

    private GeminiApiClient mGeminiApiClient;
    private boolean mIsTerminalMaximized = false;
    private boolean mIsTerminalMinimized = false;
    private int mAutoFeedbackCount = 0;

    // Image Attachment Components
    private ImageButton mBtnAttachImage;
    private RelativeLayout mLayoutImagePreview;
    private ImageView mImgAttachedPreview;
    private ImageButton mBtnRemoveAttachedImage;
    private String mPendingAttachedImageBase64 = null;
    private static final int REQUEST_CODE_PICK_IMAGE = 2001;

    // Terminal Execution Status Components
    private LinearLayout mLayoutTerminalStatus;
    private TextView mTvTerminalStatus;
    private boolean mIsGeneratingResponse = false;
    private View mBtnTerminalCtrlC;
    private boolean mIsDeviceRooted = false;
    private LocalAiApiClient mLocalAiApiClient;
    private OpenAiApiClient mOpenAiApiClient;

    private String mExecutingCommand = "";
    private final Handler mTerminalHandler = new Handler(Looper.getMainLooper());

    private void saveCurrentChatHistory() {
        if (mChatAdapter != null) {
            ChatHistoryStorage.saveChatHistory(this, mChatAdapter.getMessageList());
        }
    }

    private void ensureOllamaServerStarted() {
        Log.d("TermuxAi_OllamaServer", "Checking Ollama server health at http://127.0.0.1:11434...");
        if (mLocalAiApiClient == null) mLocalAiApiClient = new LocalAiApiClient();
        mLocalAiApiClient.fetchLocalModels(new LocalAiApiClient.LocalModelsCallback() {
            @Override
            public void onModelsLoaded(List<String> models) {
                Log.d("TermuxAi_OllamaServer", "Ollama server is active and running! Loaded models: " + models);
            }

            @Override
            public void onError(String error) {
                Log.w("TermuxAi_OllamaServer", "Ollama server offline (" + error + "). Auto-starting Ollama daemon with nohup...");
                String daemonCmd = "if command -v ollama > /dev/null 2>&1; then " +
                        "OLLAMA_HOST=0.0.0.0:11434 OLLAMA_ORIGINS=\"*\" nohup ollama serve > /dev/null 2>&1 & disown; " +
                        "else " +
                        "pkg update -y -o Dpkg::Options::=\"--force-confdef\" -o Dpkg::Options::=\"--force-confnew\" && pkg install ollama -y && OLLAMA_HOST=0.0.0.0:11434 OLLAMA_ORIGINS=\"*\" nohup ollama serve > /dev/null 2>&1 & disown; " +
                        "fi";
                executeTerminalCommand(daemonCmd, false);

                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    Log.d("TermuxAi_OllamaServer", "Re-checking Ollama server health after daemon startup...");
                    if (mLocalAiApiClient != null) {
                        mLocalAiApiClient.fetchLocalModels(new LocalAiApiClient.LocalModelsCallback() {
                            @Override
                            public void onModelsLoaded(List<String> models) {
                                Log.d("TermuxAi_OllamaServer", "Ollama server started successfully! Loaded models: " + models);
                            }

                            @Override
                            public void onError(String err) {
                                Log.w("TermuxAi_OllamaServer", "Ollama server still starting up (" + err + ")...");
                            }
                        });
                    }
                }, 4000);
            }
        });
    }

    private final List<String> mPendingSubCommands = new ArrayList<>();
    private String mOriginalFullCommand = "";
    private String mFullCommandStartTranscript = "";
    private boolean mIsQueueExecuting = false;
    private String mLastObservedTranscript = "";
    private long mLastActivityTimestamp = System.currentTimeMillis();

    private void executeNextSubCommandFromQueue(TerminalSession session) {
        if (session == null) return;
        if (mPendingSubCommands.isEmpty()) {
            if (mIsQueueExecuting) {
                mIsQueueExecuting = false;
                if (mLayoutTerminalStatus != null) {
                    mLayoutTerminalStatus.setVisibility(View.GONE);
                }
                TextView tvLiveProgress = findViewById(R.id.tv_terminal_live_progress);
                if (tvLiveProgress != null) {
                    tvLiveProgress.setVisibility(View.GONE);
                }
                captureAndSendTerminalOutputToGemini(session, mOriginalFullCommand, mFullCommandStartTranscript, false);
            }
            return;
        }

        String nextCmd = mPendingSubCommands.remove(0);
        mExecutingCommand = nextCmd;
        mLastObservedTranscript = "";
        mLastActivityTimestamp = System.currentTimeMillis();

        if (mLayoutTerminalStatus != null && mTvTerminalStatus != null) {
            mTvTerminalStatus.setText("⚡ Eksekusi: " + nextCmd);
            mLayoutTerminalStatus.setVisibility(View.VISIBLE);
        }

        session.write(nextCmd + "\n");
    }

    private static final Pattern DYNAMIC_PROGRESS_PATTERN = Pattern.compile(
            "(\\d{1,3}(?:\\.\\d+)?%|\\[\\d+/\\d+\\]|\\b\\d+/\\d+\\b|\\d+(?:\\.\\d+)?\\s*(?:KB|MB|GB|B)/s|Step\\s*\\d+/\\d+|\\[[#=\\->\\s]{3,}\\])",
            Pattern.CASE_INSENSITIVE
    );

    private String parseDynamicRealtimeProgress(String transcript) {
        if (transcript == null || transcript.trim().isEmpty()) return null;
        String[] lines = transcript.trim().split("\n");
        if (lines.length == 0) return null;

        for (int i = lines.length - 1; i >= Math.max(0, lines.length - 5); i--) {
            Matcher m = DYNAMIC_PROGRESS_PATTERN.matcher(lines[i]);
            if (m.find()) {
                String g = m.group(1);
                if (g != null) {
                    String match = g.trim();
                    if (match.length() > 22) {
                        match = match.substring(0, 22) + "...";
                    }
                    return match;
                }
            }
        }
        return null;
    }

    private boolean isDecompilingOrBuilding(String transcript) {
        if (transcript == null || transcript.trim().isEmpty()) return false;
        String lower = transcript.toLowerCase();
        return lower.contains("decoding") || lower.contains("decompiling") ||
               lower.contains("compiling") || lower.contains("building") ||
               lower.contains("packaging") || lower.contains("downloading");
    }

    private boolean hasErrorInTranscript(String transcript) {
        if (transcript == null || transcript.trim().isEmpty()) return false;
        String lower = transcript.toLowerCase();
        return lower.contains("command not found") || lower.contains("permission denied") ||
               lower.contains("no such file or directory") || lower.contains("failed to fetch");
    }

    public void onTerminalOutputChanged(TerminalSession session) {
        if (session == null || !mIsQueueExecuting) return;

        String transcript = (session.getEmulator() != null && session.getEmulator().getScreen() != null)
                ? session.getEmulator().getScreen().getTranscriptText() : "";

        long now = System.currentTimeMillis();

        if (!transcript.equals(mLastObservedTranscript)) {
            mLastObservedTranscript = transcript;
            mLastActivityTimestamp = now;
        }

        long elapsedSec = (now - mLastActivityTimestamp) / 1000;
        String dynamicProg = parseDynamicRealtimeProgress(transcript);

        TextView tvLiveProgress = findViewById(R.id.tv_terminal_live_progress);
        if (tvLiveProgress != null) {
            if (dynamicProg != null) {
                tvLiveProgress.setText("⏬ " + dynamicProg);
                tvLiveProgress.setVisibility(View.VISIBLE);
            } else if (isDecompilingOrBuilding(transcript)) {
                tvLiveProgress.setText("⚙️ Processing...");
                tvLiveProgress.setVisibility(View.VISIBLE);
            } else if (elapsedSec > 1 && mIsQueueExecuting) {
                tvLiveProgress.setText("⚡ Executing (" + elapsedSec + "s)");
                tvLiveProgress.setVisibility(View.VISIBLE);
            } else {
                tvLiveProgress.setVisibility(View.GONE);
            }
        }

        if (mTvTerminalStatus != null && mExecutingCommand != null) {
            if (dynamicProg != null) {
                mTvTerminalStatus.setText("⚡ " + mExecutingCommand + " (" + dynamicProg + ")");
                mTvTerminalStatus.setTextColor(0xFF00E676);
            } else if (hasErrorInTranscript(transcript)) {
                mTvTerminalStatus.setText("⚠️ Error: " + mExecutingCommand);
                mTvTerminalStatus.setTextColor(0xFFEF4444);
            } else {
                mTvTerminalStatus.setText("⚡ Eksekusi: " + mExecutingCommand);
                mTvTerminalStatus.setTextColor(0xFF00E676);
            }
        }

        if (hasPromptAtEnd(transcript)) {
            mTerminalHandler.removeCallbacksAndMessages(null);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                executeNextSubCommandFromQueue(session);
            }, 300);
            return;
        }

        if (now - mLastActivityTimestamp > 60000) {
            mTerminalHandler.removeCallbacksAndMessages(null);
            mIsQueueExecuting = false;
            if (mLayoutTerminalStatus != null) {
                mLayoutTerminalStatus.setVisibility(View.GONE);
            }
            if (tvLiveProgress != null) {
                tvLiveProgress.setVisibility(View.GONE);
            }
            captureAndSendTerminalOutputToGemini(session, mOriginalFullCommand, mFullCommandStartTranscript, true);
        }
    }

    private void checkDeviceRootStatus() {
        new Thread(() -> {
            try {
                Process process = Runtime.getRuntime().exec(new String[]{"su", "-c", "id"});
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
                String line = reader.readLine();
                if (line != null && line.contains("uid=0(root)")) {
                    mIsDeviceRooted = true;
                }
                process.waitFor();
            } catch (Exception e) {
                mIsDeviceRooted = false;
            }
        }).start();
    }

    private void setGeneratingState(boolean generating) {
        mIsGeneratingResponse = generating;
        if (mBtnSendChat != null) {
            if (generating) {
                mBtnSendChat.setImageResource(R.drawable.ic_stop);
                mBtnSendChat.setContentDescription("Stop");
            } else {
                mBtnSendChat.setImageResource(R.drawable.ic_send);
                mBtnSendChat.setContentDescription("Send");
            }
        }
    }

    /**
     * The {@link TermuxActivity} broadcast receiver for various things like terminal style configuration changes.
     */
    private final BroadcastReceiver mTermuxActivityBroadcastReceiver = new TermuxActivityBroadcastReceiver();

    /**
     * The last toast shown, used cancel current toast before showing new in {@link #showToast(String, boolean)}.
     */
    Toast mLastToast;

    /**
     * If between onResume() and onStop(). Note that only one session is in the foreground of the terminal view at the
     * time, so if the session causing a change is not in the foreground it should probably be treated as background.
     */
    private boolean mIsVisible;

    /**
     * If onResume() was called after onCreate().
     */
    private boolean mIsOnResumeAfterOnCreate = false;

    /**
     * If activity was restarted like due to call to {@link #recreate()} after receiving
     * {@link TERMUX_ACTIVITY#ACTION_RELOAD_STYLE}, system dark night mode was changed or activity
     * was killed by android.
     */
    private boolean mIsActivityRecreated = false;

    /**
     * The {@link TermuxActivity} is in an invalid state and must not be run.
     */
    private boolean mIsInvalidState;

    private int mNavBarHeight;

    private float mTerminalToolbarDefaultHeight;


    private static final int CONTEXT_MENU_SELECT_URL_ID = 0;
    private static final int CONTEXT_MENU_SHARE_TRANSCRIPT_ID = 1;
    private static final int CONTEXT_MENU_SHARE_SELECTED_TEXT = 10;
    private static final int CONTEXT_MENU_AUTOFILL_USERNAME = 11;
    private static final int CONTEXT_MENU_AUTOFILL_PASSWORD = 2;
    private static final int CONTEXT_MENU_RESET_TERMINAL_ID = 3;
    private static final int CONTEXT_MENU_KILL_PROCESS_ID = 4;
    private static final int CONTEXT_MENU_STYLING_ID = 5;
    private static final int CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON = 6;
    private static final int CONTEXT_MENU_HELP_ID = 7;
    private static final int CONTEXT_MENU_SETTINGS_ID = 8;
    private static final int CONTEXT_MENU_REPORT_ID = 9;

    private static final String ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input";
    private static final String ARG_ACTIVITY_RECREATED = "activity_recreated";

    private static final String LOG_TAG = "TermuxActivity";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Logger.logDebug(LOG_TAG, "onCreate");
        mIsOnResumeAfterOnCreate = true;

        if (savedInstanceState != null)
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false);

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false);

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties();
        reloadProperties();

        setActivityTheme();

        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_termux);

        // Load termux shared preferences
        // This will also fail if TermuxConstants.TERMUX_PACKAGE_NAME does not equal applicationId
        mPreferences = TermuxAppSharedPreferences.build(this, true);
        if (mPreferences == null) {
            // An AlertDialog should have shown to kill the app, so we don't continue running activity code
            mIsInvalidState = true;
            return;
        }

        setMargins();

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view);
        mTermuxActivityRootView.setActivity(this);
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view);
        mTermuxActivityRootView.setOnApplyWindowInsetsListener(new TermuxActivityRootView.WindowInsetsListener());

        View content = findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            mNavBarHeight = insets.getSystemWindowInsetBottom();
            return insets;
        });

        if (mProperties.isUsingFullScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        setTermuxTerminalViewAndClients();

        setTerminalToolbarView(savedInstanceState);

        setSettingsButtonView();

        setNewSessionButtonView();

        setToggleKeyboardView();

        registerForContextMenu(mTerminalView);

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        try {
            // Start the {@link TermuxService} and make it run regardless of who is bound to it
            Intent serviceIntent = new Intent(this, TermuxService.class);
            startService(serviceIntent);

            // Attempt to bind to the service, this will call the {@link #onServiceConnected(ComponentName, IBinder)}
            // callback if it succeeds.
            if (!bindService(serviceIntent, this, 0))
                throw new RuntimeException("bindService() failed");
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG,"TermuxActivity failed to start TermuxService", e);
            Logger.showToast(this,
                getString(e.getMessage() != null && e.getMessage().contains("app is in background") ?
                    R.string.error_termux_service_start_failed_bg : R.string.error_termux_service_start_failed_general),
                true);
            mIsInvalidState = true;
            return;
        }

        // Initialize Gemini Chat AI & Live Terminal Shell UI
        setupGeminiAndTerminalChatUI();

        // Send the {@link TermuxConstants#BROADCAST_TERMUX_OPENED} broadcast to notify apps that Termux
        // app has been opened.
        TermuxUtils.sendTermuxOpenedBroadcast(this);
    }

    private void silenceTerminalWelcomeMOTD() {
        try {
            File hushlogin = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".hushlogin");
            if (!hushlogin.exists()) {
                File parent = hushlogin.getParentFile();
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                hushlogin.createNewFile();
            }

            File motd = new File(TermuxConstants.TERMUX_ETC_PREFIX_DIR_PATH, "motd");
            if (motd.exists()) {
                motd.delete();
            }

            File termuxMotd = new File(TermuxConstants.TERMUX_DATA_HOME_DIR_PATH, "motd");
            if (termuxMotd.exists()) {
                termuxMotd.delete();
            }
        } catch (Exception ignored) {}
    }

    private void updateHeaderTitle(String modelName) {
        TextView tvHeader = findViewById(R.id.tv_header_title);
        TextView tvStatus = findViewById(R.id.tv_connection_status);

        if (tvHeader != null) {
            String name = (modelName != null && !modelName.trim().isEmpty()) ? modelName.trim() : "Gemini";
            tvHeader.setText("TermuxAi – " + name);
        }

        if (tvStatus != null) {
            String key = ApiKeyManager.getActiveApiKey(this);
            String provider = ApiKeyManager.getKeyProviderTag(key);
            if (modelName != null && (modelName.contains("mimo") || modelName.contains("gpt") || modelName.contains("deepseek"))) {
                tvStatus.setText("Terhubung dengan " + provider + " API");
            } else if (modelName != null && modelName.startsWith("[LOCAL]")) {
                tvStatus.setText("Terhubung dengan Local AI Offline");
            } else {
                tvStatus.setText("Terhubung dengan " + provider + " API");
            }
        }
    }

    private void setupGeminiAndTerminalChatUI() {
        silenceTerminalWelcomeMOTD();
        checkDeviceRootStatus();

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            TerminalSession session = getCurrentSession();
            if (session == null && mTermuxService != null && !mTermuxService.getTermuxSessions().isEmpty()) {
                session = mTermuxService.getTermuxSessions().get(0).getTerminalSession();
            }
            if (session != null) {
                session.write("\033[2J\033[H");
            }
        }, 1000);

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            SharedPreferences p = getSharedPreferences("gemini_prefs", MODE_PRIVATE);
            String model = p.getString("selected_model", "");
            if (model != null && model.startsWith("[LOCAL]")) {
                ensureOllamaServerStarted();
            }
        }, 2500);

        mGeminiApiClient = new GeminiApiClient();
        mLocalAiApiClient = new LocalAiApiClient();
        SharedPreferences prefs = getSharedPreferences("gemini_prefs", MODE_PRIVATE);
        String savedModel = prefs.getString("selected_model", GeminiApiClient.CANDIDATE_GEMINI_MODELS[0]);
        mGeminiApiClient.setActiveModel(savedModel);
        updateHeaderTitle(savedModel);

        mLayoutTerminalStatus = findViewById(R.id.layout_terminal_status);
        mTvTerminalStatus = findViewById(R.id.tv_terminal_status);

        mRvChatMessages = findViewById(R.id.rv_chat_messages);
        if (mRvChatMessages != null) {
            mRvChatMessages.setLayoutManager(new LinearLayoutManager(this));
            mChatAdapter = new ChatAdapter(this::executeTerminalCommand);
            mRvChatMessages.setAdapter(mChatAdapter);

            List<ChatMessage> savedHistory = ChatHistoryStorage.loadChatHistory(this);
            if (savedHistory == null || savedHistory.isEmpty()) {
                String activeModel = mGeminiApiClient != null ? mGeminiApiClient.getActiveModel() : "gemini-1.5-flash";
                mChatAdapter.addMessage(new ChatMessage(
                    UUID.randomUUID().toString(),
                    ChatMessage.SENDER_GEMINI,
                    "Halo! Saya TermuxAi Assistant. Saya terhubung dengan terminal live Termux Anda. Ada yang bisa saya bantu atau periksa di HP Anda?",
                    null,
                    null,
                    activeModel,
                    System.currentTimeMillis()
                ));
                saveCurrentChatHistory();
            } else {
                mChatAdapter.setMessages(savedHistory);
                mRvChatMessages.scrollToPosition(mChatAdapter.getItemCount() - 1);
            }
        }

        mEtChatInput = findViewById(R.id.et_chat_input);
        mBtnSendChat = findViewById(R.id.btn_send_chat);
        if (mBtnSendChat != null) {
            mBtnSendChat.setOnClickListener(v -> {
                if (mIsGeneratingResponse) {
                    if (mGeminiApiClient != null) {
                        mGeminiApiClient.cancelRequest();
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                    }
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    setGeneratingState(false);
                    Toast.makeText(this, "Permintaan dihentikan.", Toast.LENGTH_SHORT).show();
                } else {
                    sendChatMessage();
                }
            });
        }
        if (mEtChatInput != null) {
            mEtChatInput.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    collapseTerminalWindow();
                }
            });
            mEtChatInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendChatMessage();
                    return true;
                }
                return false;
            });
        }

        mBtnAttachImage = findViewById(R.id.btn_attach_image);
        mLayoutImagePreview = findViewById(R.id.layout_image_preview);
        mImgAttachedPreview = findViewById(R.id.img_attached_preview);
        mBtnRemoveAttachedImage = findViewById(R.id.btn_remove_attached_image);

        if (mBtnAttachImage != null) {
            mBtnAttachImage.setOnClickListener(v -> openImagePicker());
        }

        if (mBtnRemoveAttachedImage != null) {
            mBtnRemoveAttachedImage.setOnClickListener(v -> clearAttachedImage());
        }

        mBtnApiKey = findViewById(R.id.btn_api_key);
        if (mBtnApiKey != null) {
            mBtnApiKey.setOnClickListener(v -> showApiKeyDialog());
        }

        mBtnClearChat = findViewById(R.id.btn_clear_chat);
        if (mBtnClearChat != null) {
            mBtnClearChat.setOnClickListener(v -> {
                if (mChatAdapter != null) {
                    mChatAdapter.clearMessages();
                    ChatHistoryStorage.clearChatHistory(this);
                    Toast.makeText(this, "Riwayat chat telah dibersihkan.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        mCardFloatingTerminal = findViewById(R.id.card_floating_terminal);
        mBtnTerminalMaximize = findViewById(R.id.btn_terminal_maximize);
        mBtnTerminalMinimize = findViewById(R.id.btn_terminal_minimize);
        mBtnTerminalClose = findViewById(R.id.btn_terminal_close);
        mBtnTerminalCtrlC = findViewById(R.id.btn_terminal_ctrl_c);

        ImageButton btnToggleExtraKeys = findViewById(R.id.btn_toggle_extra_keys);
        if (btnToggleExtraKeys != null) {
            btnToggleExtraKeys.setOnClickListener(v -> {
                ViewPager pager = getTerminalToolbarViewPager();
                if (pager != null) {
                    boolean show = (pager.getVisibility() != View.VISIBLE);
                    setTerminalToolbarVisibility(show);
                }
            });
        }

        if (mBtnTerminalCtrlC != null) {
            mBtnTerminalCtrlC.setOnClickListener(v -> {
                TerminalSession session = getCurrentSession();
                if (session == null && mTermuxService != null && !mTermuxService.getTermuxSessions().isEmpty()) {
                    session = mTermuxService.getTermuxSessions().get(0).getTerminalSession();
                }
                if (session != null) {
                    session.write("\u0003"); // Ctrl+C (SIGINT)
                    Toast.makeText(this, "Mengirim Ctrl+C (Interrupt)...", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Terminal Session tidak aktif.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (mBtnTerminalClose != null) {
            mBtnTerminalClose.setOnClickListener(v -> {
                if (mCardFloatingTerminal != null) {
                    mCardFloatingTerminal.setVisibility(View.GONE);
                }
                setTerminalToolbarVisibility(false);
            });
        }

        if (mBtnTerminalMinimize != null) {
            mBtnTerminalMinimize.setOnClickListener(v -> {
                if (mIsTerminalMinimized) {
                    expandTerminalWindow();
                } else {
                    collapseTerminalWindow();
                }
            });
        }

        if (mBtnTerminalMaximize != null) {
            mBtnTerminalMaximize.setOnClickListener(v -> {
                if (mCardFloatingTerminal == null) return;
                ViewGroup.LayoutParams params = mCardFloatingTerminal.getLayoutParams();
                if (mIsTerminalMaximized) {
                    params.height = (int) (360 * getResources().getDisplayMetrics().density);
                    mIsTerminalMaximized = false;
                } else {
                    params.height = (int) (520 * getResources().getDisplayMetrics().density);
                    mIsTerminalMaximized = true;
                }
                mCardFloatingTerminal.setLayoutParams(params);
            });
        }

        mEtShellInput = findViewById(R.id.et_shell_input);
        mBtnSendShell = findViewById(R.id.btn_send_shell);
        if (mBtnSendShell != null) {
            mBtnSendShell.setOnClickListener(v -> sendShellCommandFromInput());
        }
        if (mEtShellInput != null) {
            mEtShellInput.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    expandTerminalWindow();
                }
            });
            mEtShellInput.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendShellCommandFromInput();
                    return true;
                }
                return false;
            });
        }

        if (mTerminalView != null) {
            // Ukuran huruf lebih besar dan tegas (17sp) dengan gaya font Monospace Modern
            mTerminalView.setTextSize(17);
            mTerminalView.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));

            mTerminalView.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    expandTerminalWindow();
                }
            });
        }
    }

    public void setTerminalToolbarVisibility(boolean visible) {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager != null) {
            terminalToolbarViewPager.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    public void expandTerminalWindow() {
        if (mCardFloatingTerminal == null) return;
        mCardFloatingTerminal.setVisibility(View.VISIBLE);
        ViewGroup.LayoutParams params = mCardFloatingTerminal.getLayoutParams();
        params.height = (int) (360 * getResources().getDisplayMetrics().density);
        mIsTerminalMinimized = false;
        mCardFloatingTerminal.setLayoutParams(params);
    }

    public void collapseTerminalWindow() {
        if (mCardFloatingTerminal == null) return;
        ViewGroup.LayoutParams params = mCardFloatingTerminal.getLayoutParams();
        params.height = (int) (40 * getResources().getDisplayMetrics().density);
        mIsTerminalMinimized = true;
        mCardFloatingTerminal.setLayoutParams(params);
        setTerminalToolbarVisibility(false);
    }

    private void sendShellCommandFromInput() {
        if (mEtShellInput == null) return;
        String command = mEtShellInput.getText().toString().trim();
        if (command.isEmpty()) return;
        mEtShellInput.setText("");
        executeTerminalCommand(command);
    }

    private String sanitizeTerminalCommand(String command) {
        if (command == null) return "";
        String sanitized = command.trim();

        sanitized = sanitized.replaceAll("[\r\n]+", " && ");

        while (sanitized.endsWith("\\")) {
            sanitized = sanitized.substring(0, sanitized.length() - 1).trim();
        }

        int doubleQuotes = 0;
        for (int i = 0; i < sanitized.length(); i++) {
            if (sanitized.charAt(i) == '"' && (i == 0 || sanitized.charAt(i - 1) != '\\')) {
                doubleQuotes++;
            }
        }
        if (doubleQuotes % 2 != 0) {
            sanitized = sanitized + "\"";
        }

        int singleQuotes = 0;
        for (int i = 0; i < sanitized.length(); i++) {
            if (sanitized.charAt(i) == '\'' && (i == 0 || sanitized.charAt(i - 1) != '\\')) {
                singleQuotes++;
            }
        }
        if (singleQuotes % 2 != 0) {
            sanitized = sanitized + "'";
        }

        int openParen = 0;
        int closeParen = 0;
        for (int i = 0; i < sanitized.length(); i++) {
            char c = sanitized.charAt(i);
            if (c == '(') openParen++;
            else if (c == ')') closeParen++;
        }
        while (openParen > closeParen) {
            sanitized = sanitized + ")";
            closeParen++;
        }

        return sanitized;
    }

    private List<String> parseSubCommandsSmartly(String sanitizedCommand) {
        List<String> list = new ArrayList<>();
        if (sanitizedCommand == null || sanitizedCommand.trim().isEmpty()) return list;

        String lower = sanitizedCommand.toLowerCase();
        boolean hasLoopOrBlock = lower.contains("for ") || lower.contains("if ") ||
                                 lower.contains("while ") || lower.contains("until ") ||
                                 lower.startsWith("su ") || lower.startsWith("su -") ||
                                 lower.contains("su -c") || lower.contains("sh -c");

        if (hasLoopOrBlock) {
            list.add(sanitizedCommand.trim());
            return list;
        }

        StringBuilder current = new StringBuilder();
        boolean inDoubleQuote = false;
        boolean inSingleQuote = false;

        for (int i = 0; i < sanitizedCommand.length(); i++) {
            char c = sanitizedCommand.charAt(i);

            if (c == '"' && !inSingleQuote && (i == 0 || sanitizedCommand.charAt(i - 1) != '\\')) {
                inDoubleQuote = !inDoubleQuote;
                current.append(c);
            } else if (c == '\'' && !inDoubleQuote && (i == 0 || sanitizedCommand.charAt(i - 1) != '\\')) {
                inSingleQuote = !inSingleQuote;
                current.append(c);
            } else if (!inDoubleQuote && !inSingleQuote && (c == ';' || c == '\n' || c == '\r')) {
                if (current.length() > 0 && !current.toString().trim().isEmpty()) {
                    list.add(current.toString().trim());
                }
                current.setLength(0);
            } else if (!inDoubleQuote && !inSingleQuote && c == '&' && i + 1 < sanitizedCommand.length() && sanitizedCommand.charAt(i + 1) == '&') {
                if (current.length() > 0 && !current.toString().trim().isEmpty()) {
                    list.add(current.toString().trim());
                }
                current.setLength(0);
                i++;
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0 && !current.toString().trim().isEmpty()) {
            list.add(current.toString().trim());
        }

        return list;
    }

    private static final Pattern MKDIR_PATTERN = Pattern.compile(
            "\\[?(?:ACTION:MKDIR|MKDIR|FOLDER):([^\\]\\r\\n]+)\\]?",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern COPY_PATTERN = Pattern.compile(
            "\\[?(?:ACTION:COPY|COPY|CP):([^:\\]\\r\\n]+):([^\\]\\r\\n]+)\\]?",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern WRITE_FILE_PATTERN = Pattern.compile(
            "\\[?(?:ACTION:WRITE_FILE|WRITE_FILE|SCRIPT|FILE):([^:\\]\\r\\n]+):([A-Za-z0-9+/=\\r\\n]+)\\]?",
            Pattern.CASE_INSENSITIVE
    );

    public void executeTerminalCommand(String command) {
        executeTerminalCommand(command, true);
    }

    public void executeTerminalCommand(final String command, final boolean sendFeedbackToGemini) {
        if (command == null || command.trim().isEmpty()) return;
        TerminalSession session = getCurrentSession();
        if (session == null && mTermuxService != null && !mTermuxService.getTermuxSessions().isEmpty()) {
            session = mTermuxService.getTermuxSessions().get(0).getTerminalSession();
        }

        if (session != null) {
            String trimmed = command.trim();

            Matcher mkdirMatcher = MKDIR_PATTERN.matcher(trimmed);
            if (mkdirMatcher.find()) {
                String folderName = mkdirMatcher.group(1);
                if (folderName != null && !folderName.trim().isEmpty()) {
                    String mkdirCmd = "mkdir -p \"" + folderName.trim() + "\" && echo \"=== FOLDER BERHASIL DIBUAT: " + folderName.trim() + " ===\"";
                    executeTerminalCommand(mkdirCmd, sendFeedbackToGemini);
                    return;
                }
            }

            Matcher copyMatcher = COPY_PATTERN.matcher(trimmed);
            if (copyMatcher.find()) {
                String src = copyMatcher.group(1);
                String dst = copyMatcher.group(2);
                if (src != null && dst != null) {
                    String copyCmd = "cp -r \"" + src.trim() + "\" \"" + dst.trim() + "\" && echo \"=== BERHASIL DISALIN: " + src.trim() + " -> " + dst.trim() + " ===\"";
                    executeTerminalCommand(copyCmd, sendFeedbackToGemini);
                    return;
                }
            }

            Matcher writeMatcher = WRITE_FILE_PATTERN.matcher(trimmed);
            if (writeMatcher.find()) {
                String fileName = writeMatcher.group(1);
                String base64Content = writeMatcher.group(2);
                if (fileName != null && base64Content != null) {
                    fileName = fileName.trim();
                    base64Content = base64Content.replaceAll("\\s+", "").trim();
                    String writeShellCmd = "echo \"" + base64Content + "\" | base64 -d > \"" + fileName + "\" && chmod +x \"" + fileName + "\" && echo \"=== SKRIP BERHASIL DIBUAT: " + fileName + " ===\"";
                    executeTerminalCommand(writeShellCmd, sendFeedbackToGemini);
                    return;
                }
            }

            String sanitized = sanitizeTerminalCommand(command);

            if (sanitized.equalsIgnoreCase("CTRL_C") || sanitized.equalsIgnoreCase("CTRL+C") || sanitized.equals("\u0003")) {
                session.write("\u0003");
                Toast.makeText(this, "Gemini mengirim Ctrl+C (Interrupt)...", Toast.LENGTH_SHORT).show();
                return;
            }

            mPendingSubCommands.clear();
            mPendingSubCommands.addAll(parseSubCommandsSmartly(sanitized));

            if (mPendingSubCommands.isEmpty()) return;

            mOriginalFullCommand = command;
            mFullCommandStartTranscript = (session.getEmulator() != null && session.getEmulator().getScreen() != null)
                    ? session.getEmulator().getScreen().getTranscriptText() : "";
            mIsQueueExecuting = sendFeedbackToGemini;

            expandTerminalWindow();
            executeNextSubCommandFromQueue(session);
        } else {
            Toast.makeText(this, "Terminal Session belum siap.", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean hasPromptAtEnd(String transcriptText) {
        if (transcriptText == null) return false;
        String trimmed = transcriptText.trim();
        if (trimmed.isEmpty()) return false;
        String[] lines = trimmed.split("\n");
        String lastLine = lines[lines.length - 1].trim();
        return lastLine.endsWith("$") || lastLine.endsWith("#") || lastLine.endsWith("~$") || lastLine.endsWith("~#") ||
               lastLine.endsWith("$ ") || lastLine.endsWith("# ");
    }

    private boolean isWaitingForContinuationPrompt(String outputText) {
        if (outputText == null) return false;
        String trimmed = outputText.trim();
        if (trimmed.isEmpty()) return false;
        String[] lines = trimmed.split("\n");
        String lastLine = lines[lines.length - 1].trim();
        return lastLine.endsWith(">") || lastLine.equals(">");
    }

    private void captureAndSendTerminalOutputToGemini(TerminalSession session, String command, String beforeText, boolean isStuck) {
        if (session == null || session.getEmulator() == null || session.getEmulator().getScreen() == null) return;

        String afterText = session.getEmulator().getScreen().getTranscriptText();
        String newOutput = extractNewTerminalOutput(beforeText, afterText, command);

        if (newOutput == null || newOutput.trim().isEmpty()) {
            newOutput = "(Terminal tidak menghasilkan output teks / selesai tanpa pesan)";
        } else if (newOutput.length() > 2500) {
            newOutput = "... [Teks output awal dipotong otomatis untuk menghemat token] ...\n" +
                    newOutput.substring(newOutput.length() - 2500);
        }

        String stuckWarning = isStuck ? "\n\n[PERINGATAN SISTEM: Perintah di atas terdeteksi MACET/STUCK (tidak ada perubahan output selama beberapa detik tanpa kembali ke prompt shell)]" : "";

        if (isWaitingForContinuationPrompt(newOutput)) {
            stuckWarning += "\n\n[PERINGATAN SISTEM: Terminal menampilkan prompt '>' (menunggu penutup tanda kutip atau perintah multi-line)]";
        }

        String feedbackPrompt = "[SISTEM OUTPUT TERMINAL]\n" +
                "Perintah terminal yang dijalankan: `" + command + "`\n" +
                "Hasil output dari terminal:\n" +
                "```\n" + newOutput + "\n```" + stuckWarning + "\n\n" +
                "Analisis hasil output terminal di atas. Jelaskan hasilnya kepada pengguna dalam bahasa Indonesia yang ramah dan ringkas. " +
                "Jika proses macet (stuck), jelaskan penyebabnya (misalnya sedang kompilasi sumber berat atau menunggu input) dan berikan solusi perintah perbaikan atau tombol interupsi menggunakan tag [ACTION:TERMINAL:perintah_solusi].";

        if (mChatAdapter != null) {
            ChatMessage feedbackMsg = new ChatMessage(
                UUID.randomUUID().toString(),
                ChatMessage.SENDER_USER,
                feedbackPrompt,
                null,
                null,
                null,
                false, // MCP-Style Hidden Tool Output (disembunyikan dari UI, dibaca oleh AI di background)
                System.currentTimeMillis()
            );
            mChatAdapter.addMessage(feedbackMsg);
            saveCurrentChatHistory();
        }

        sendPromptWithAutoRotation(feedbackPrompt, 0, false);
    }

    private String extractNewTerminalOutput(String beforeText, String afterText, String command) {
        if (afterText == null) return "";
        if (beforeText == null) beforeText = "";

        String newDiff = afterText;
        if (afterText.length() > beforeText.length()) {
            newDiff = afterText.substring(beforeText.length());
        }

        if (newDiff.trim().isEmpty()) {
            return "(Terminal tidak menghasilkan output teks / selesai tanpa pesan)";
        }

        String[] lines = newDiff.split("\r?\n");
        StringBuilder cleanedOutput = new StringBuilder();

        for (int i = 0; i < lines.length; i++) {
            String rawLine = lines[i];
            String trimmedLine = rawLine.trim();

            if (i == lines.length - 1 && isPromptLine(trimmedLine)) {
                continue;
            }

            if (i == 0 && (trimmedLine.startsWith("$ ") || trimmedLine.startsWith("# ") || trimmedLine.startsWith("~$ ") || trimmedLine.startsWith("~# "))) {
                int promptEnd = trimmedLine.indexOf(' ') + 1;
                if (promptEnd > 0 && promptEnd < trimmedLine.length()) {
                    String afterPrompt = trimmedLine.substring(promptEnd).trim();
                    if (command != null && afterPrompt.equals(command.trim())) {
                        continue;
                    }
                }
            }

            if (cleanedOutput.length() > 0) {
                cleanedOutput.append("\n");
            }
            cleanedOutput.append(rawLine);
        }

        String result = cleanedOutput.toString().trim();
        return result.isEmpty() ? "(Terminal tidak menghasilkan output teks / selesai tanpa pesan)" : result;
    }

    private boolean isPromptLine(String line) {
        if (line == null) return false;
        String trimmed = line.trim();
        return trimmed.endsWith("$") || trimmed.endsWith("#") || trimmed.endsWith("~$") || trimmed.endsWith("~#") ||
               trimmed.equals("$") || trimmed.equals("#");
    }

    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        try {
            startActivityForResult(Intent.createChooser(intent, "Pilih Gambar"), REQUEST_CODE_PICK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak dapat membuka galeri gambar.", Toast.LENGTH_SHORT).show();
        }
    }

    private void clearAttachedImage() {
        mPendingAttachedImageBase64 = null;
        if (mLayoutImagePreview != null) {
            mLayoutImagePreview.setVisibility(View.GONE);
        }
        if (mImgAttachedPreview != null) {
            mImgAttachedPreview.setImageDrawable(null);
        }
    }

    private void handlePickedImage(Uri uri) {
        try {
            InputStream inputStream = getContentResolver().openInputStream(uri);
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            if (inputStream != null) inputStream.close();

            if (bitmap != null) {
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream);
                byte[] imageBytes = outputStream.toByteArray();
                mPendingAttachedImageBase64 = Base64.encodeToString(imageBytes, Base64.NO_WRAP);

                if (mImgAttachedPreview != null) {
                    mImgAttachedPreview.setImageBitmap(bitmap);
                }
                if (mLayoutImagePreview != null) {
                    mLayoutImagePreview.setVisibility(View.VISIBLE);
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "Gagal memuat gambar: " + e.getLocalizedMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void scrollToLatestMessage() {
        if (mRvChatMessages != null && mChatAdapter != null) {
            final int count = mChatAdapter.getItemCount();
            if (count > 0) {
                mRvChatMessages.post(() -> mRvChatMessages.scrollToPosition(count - 1));
            }
        }
    }

    private void sendChatMessage() {
        if (mEtChatInput == null) return;
        String prompt = mEtChatInput.getText().toString().trim();
        String imageBase64ToSend = mPendingAttachedImageBase64;

        if (prompt.isEmpty() && imageBase64ToSend == null) return;

        mEtChatInput.setText("");
        clearAttachedImage();
        mAutoFeedbackCount = 0;

        if (mChatAdapter != null) {
            mChatAdapter.addMessage(new ChatMessage(
                UUID.randomUUID().toString(),
                ChatMessage.SENDER_USER,
                prompt,
                null,
                imageBase64ToSend,
                null,
                System.currentTimeMillis()
            ));
            saveCurrentChatHistory();
            scrollToLatestMessage();
        }

        setGeneratingState(true);
        sendPromptWithAutoRotation(prompt, 0, true);
    }

    private void sendPromptWithAutoRotation(final String prompt, final int retryCount) {
        sendPromptWithAutoRotation(prompt, retryCount, true);
    }

    private void sendPromptWithAutoRotation(final String prompt, final int retryCount, final boolean isDirectUserPrompt) {
        SharedPreferences prefs = getSharedPreferences("gemini_prefs", MODE_PRIVATE);
        final String activeModel = prefs.getString("selected_model", GeminiApiClient.CANDIDATE_GEMINI_MODELS[0]);

        if (mChatAdapter != null) {
            mChatAdapter.showTypingIndicator(activeModel);
            scrollToLatestMessage();
        }

        if (activeModel != null && activeModel.startsWith("[LOCAL]")) {
            if (mLocalAiApiClient == null) mLocalAiApiClient = new LocalAiApiClient();
            mLocalAiApiClient.setActiveLocalModel(activeModel);

            List<ChatMessage> history = (mChatAdapter != null) ? mChatAdapter.getMessageList() : new ArrayList<>();
            mLocalAiApiClient.sendMessage(history, mIsDeviceRooted, new LocalAiApiClient.LocalAiCallback() {
                @Override
                public void onSuccess(String responseText, String actionCommand) {
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                        mChatAdapter.addMessage(new ChatMessage(
                            UUID.randomUUID().toString(),
                            ChatMessage.SENDER_GEMINI,
                            responseText,
                            actionCommand,
                            null,
                            activeModel,
                            System.currentTimeMillis()
                        ));
                        saveCurrentChatHistory();
                        scrollToLatestMessage();
                    }

                    if (actionCommand != null && !actionCommand.trim().isEmpty() && mAutoFeedbackCount < 10) {
                        mAutoFeedbackCount++;
                        executeTerminalCommand(actionCommand, true);
                    } else {
                        collapseTerminalWindow();
                        setGeneratingState(false);
                    }
                }

                @Override
                public void onError(String errorMessage) {
                    setGeneratingState(false);
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                    }
                    if (mChatAdapter != null && isDirectUserPrompt) {
                        mChatAdapter.addMessage(new ChatMessage(
                            UUID.randomUUID().toString(),
                            ChatMessage.SENDER_GEMINI,
                            "⚠️ " + errorMessage,
                            null,
                            null,
                            activeModel,
                            System.currentTimeMillis()
                        ));
                        scrollToLatestMessage();
                    }
                }
            });
            return;
        }

        String apiKey = ApiKeyManager.getActiveApiKey(this);
        final List<String> allKeys = ApiKeyManager.getApiKeys(this);

        if (apiKey == null || apiKey.trim().isEmpty()) {
            setGeneratingState(false);
            if (mChatAdapter != null) {
                mChatAdapter.removeTypingIndicator();
            }
            if (mChatAdapter != null && isDirectUserPrompt) {
                mChatAdapter.addMessage(new ChatMessage(
                    UUID.randomUUID().toString(),
                    ChatMessage.SENDER_GEMINI,
                    "⚠️ Belum ada API Key tersimpan. Silakan atur melalui ikon Kunci di kanan atas.",
                    null,
                    null,
                    activeModel,
                    System.currentTimeMillis()
                ));
            }
            return;
        }

        // Custom OpenAI / Xiaomi Mimo / OpenCode Zen API Flow (Keys starting with tp-, sk-, or oc_sk_)
        if (apiKey.startsWith("tp-") || apiKey.startsWith("sk-") || apiKey.startsWith("oc_sk_")) {
            if (mOpenAiApiClient == null) mOpenAiApiClient = new OpenAiApiClient();
            mOpenAiApiClient.setBaseUrl(OpenAiApiClient.resolveBaseUrlForKey(apiKey));
            mOpenAiApiClient.setActiveModel(activeModel);

            List<ChatMessage> history = (mChatAdapter != null) ? mChatAdapter.getMessageList() : new ArrayList<>();
            mOpenAiApiClient.sendMessage(apiKey, history, mIsDeviceRooted, new OpenAiApiClient.OpenAiCallback() {
                @Override
                public void onSuccess(String responseText, String actionCommand) {
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                        mChatAdapter.addMessage(new ChatMessage(
                            UUID.randomUUID().toString(),
                            ChatMessage.SENDER_GEMINI,
                            responseText,
                            actionCommand,
                            null,
                            activeModel,
                            System.currentTimeMillis()
                        ));
                        saveCurrentChatHistory();
                        scrollToLatestMessage();
                    }

                    if (actionCommand != null && !actionCommand.trim().isEmpty() && mAutoFeedbackCount < 10) {
                        mAutoFeedbackCount++;
                        executeTerminalCommand(actionCommand, true);
                    } else {
                        collapseTerminalWindow();
                        setGeneratingState(false);
                    }
                }

                @Override
                public void onError(String errorMessage) {
                    setGeneratingState(false);
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                    }
                    if ((errorMessage.contains("429") || errorMessage.toLowerCase().contains("quota") || errorMessage.toLowerCase().contains("resource_exhausted"))
                            && allKeys.size() > 1 && retryCount < allKeys.size() - 1) {
                        ApiKeyManager.rotateToNextKey(TermuxActivity.this);
                        Toast.makeText(TermuxActivity.this, "Kuota terlampaui. Otomatis merotasi ke API Key berikutnya...", Toast.LENGTH_SHORT).show();
                        sendPromptWithAutoRotation(prompt, retryCount + 1, isDirectUserPrompt);
                        return;
                    }

                    if (mChatAdapter != null && isDirectUserPrompt) {
                        mChatAdapter.addMessage(new ChatMessage(
                            UUID.randomUUID().toString(),
                            ChatMessage.SENDER_GEMINI,
                            "⚠️ " + errorMessage,
                            null,
                            null,
                            activeModel,
                            System.currentTimeMillis()
                        ));
                        scrollToLatestMessage();
                    }
                }
            });
            return;
        }

        if (mGeminiApiClient != null) {
            List<ChatMessage> history = (mChatAdapter != null) ? mChatAdapter.getMessageList() : new ArrayList<>();
            mGeminiApiClient.setActiveModel(activeModel);
            mGeminiApiClient.sendMessage(apiKey, history, mIsDeviceRooted, new GeminiApiClient.GeminiCallback() {
                @Override
                public void onSuccess(String responseText, String actionCommand) {
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                        mChatAdapter.addMessage(new ChatMessage(
                            UUID.randomUUID().toString(),
                            ChatMessage.SENDER_GEMINI,
                            responseText,
                            actionCommand,
                            null,
                            activeModel,
                            System.currentTimeMillis()
                        ));
                        saveCurrentChatHistory();
                        scrollToLatestMessage();
                    }

                    if (actionCommand != null && !actionCommand.trim().isEmpty() && mAutoFeedbackCount < 10) {
                        mAutoFeedbackCount++;
                        executeTerminalCommand(actionCommand, true);
                    } else {
                        collapseTerminalWindow();
                        setGeneratingState(false);
                    }
                }

                @Override
                public void onError(String errorMessage) {
                    setGeneratingState(false);
                    if (mLayoutTerminalStatus != null) {
                        mLayoutTerminalStatus.setVisibility(View.GONE);
                    }
                    if (mChatAdapter != null) {
                        mChatAdapter.removeTypingIndicator();
                    }
                    if ((errorMessage.contains("429") || errorMessage.toLowerCase().contains("quota") || errorMessage.toLowerCase().contains("resource_exhausted"))
                            && allKeys.size() > 1 && retryCount < allKeys.size() - 1) {
                        ApiKeyManager.rotateToNextKey(TermuxActivity.this);
                        Toast.makeText(TermuxActivity.this, "Kuota terlampaui. Otomatis merotasi ke API Key berikutnya...", Toast.LENGTH_SHORT).show();
                        sendPromptWithAutoRotation(prompt, retryCount + 1, isDirectUserPrompt);
                        return;
                    }

                    if (mChatAdapter != null && isDirectUserPrompt) {
                        mChatAdapter.addMessage(new ChatMessage(
                            UUID.randomUUID().toString(),
                            ChatMessage.SENDER_GEMINI,
                            "⚠️ " + errorMessage,
                            null,
                            null,
                            activeModel,
                            System.currentTimeMillis()
                        ));
                        scrollToLatestMessage();
                    }
                }
            });
        }
    }

    private void showApiKeyDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_api_key, null);
        final EditText etNewKey = dialogView.findViewById(R.id.et_new_api_key);
        final Button btnAddKey = dialogView.findViewById(R.id.btn_add_api_key);
        final RecyclerView rvApiKeys = dialogView.findViewById(R.id.rv_api_keys);
        final TextView tvStatus = dialogView.findViewById(R.id.tv_active_key_status);
        final Spinner spinnerGeminiModel = dialogView.findViewById(R.id.spinner_gemini_model);

        final SharedPreferences prefs = getSharedPreferences("gemini_prefs", MODE_PRIVATE);

        // Setup Dynamic Models (Gemini / Xiaomi Mimo / OpenCode Zen / Custom)
        if (spinnerGeminiModel != null) {
            String activeKey = ApiKeyManager.getActiveApiKey(this);
            boolean isCustomApi = (activeKey != null && (activeKey.startsWith("tp-") || activeKey.startsWith("sk-") || activeKey.startsWith("oc_sk_")));

            List<String> availableModelsList = new ArrayList<>();
            if (activeKey != null && activeKey.startsWith("oc_sk_")) {
                availableModelsList.addAll(Arrays.asList(OpenAiApiClient.CANDIDATE_OPENCODE_MODELS));
            } else if (isCustomApi) {
                availableModelsList.addAll(Arrays.asList(OpenAiApiClient.CANDIDATE_OPENAI_MODELS));
            } else {
                availableModelsList.addAll(Arrays.asList(GeminiApiClient.CANDIDATE_GEMINI_MODELS));
            }

            ArrayAdapter<String> modelAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, availableModelsList);
            modelAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinnerGeminiModel.setAdapter(modelAdapter);

            String currentModel = prefs.getString("selected_model", availableModelsList.get(0));

            if (activeKey != null && !activeKey.trim().isEmpty()) {
                if (isCustomApi) {
                    if (mOpenAiApiClient == null) mOpenAiApiClient = new OpenAiApiClient();
                    mOpenAiApiClient.setBaseUrl(OpenAiApiClient.resolveBaseUrlForKey(activeKey));
                    mOpenAiApiClient.fetchAvailableModels(activeKey, new OpenAiApiClient.OpenAiModelsCallback() {
                        @Override
                        public void onModelsLoaded(List<String> models) {
                            if (models != null && !models.isEmpty()) {
                                availableModelsList.clear();
                                availableModelsList.addAll(models);
                                modelAdapter.notifyDataSetChanged();

                                for (int i = 0; i < availableModelsList.size(); i++) {
                                    if (availableModelsList.get(i).equalsIgnoreCase(currentModel)) {
                                        spinnerGeminiModel.setSelection(i);
                                        break;
                                    }
                                }
                            }
                        }

                        @Override
                        public void onError(String error) {}
                    });
                } else if (mGeminiApiClient != null) {
                    mGeminiApiClient.fetchAvailableModels(activeKey, new GeminiApiClient.ModelsCallback() {
                        @Override
                        public void onModelsLoaded(List<String> models) {
                            if (models != null && !models.isEmpty()) {
                                availableModelsList.clear();
                                availableModelsList.addAll(models);
                                modelAdapter.notifyDataSetChanged();

                                for (int i = 0; i < availableModelsList.size(); i++) {
                                    if (availableModelsList.get(i).equalsIgnoreCase(currentModel)) {
                                        spinnerGeminiModel.setSelection(i);
                                        break;
                                    }
                                }
                            }
                        }

                        @Override
                        public void onError(String error) {}
                    });
                }
            }

            for (int i = 0; i < availableModelsList.size(); i++) {
                if (availableModelsList.get(i).equalsIgnoreCase(currentModel)) {
                    spinnerGeminiModel.setSelection(i);
                    break;
                }
            }

            spinnerGeminiModel.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    if (position >= 0 && position < availableModelsList.size()) {
                        String selected = availableModelsList.get(position);
                        prefs.edit().putString("selected_model", selected).apply();
                        updateHeaderTitle(selected);
                    }
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {}
            });
        }

        if (rvApiKeys != null) {
            rvApiKeys.setLayoutManager(new LinearLayoutManager(this));
        }

        final ApiKeyAdapter adapter = new ApiKeyAdapter(new ApiKeyAdapter.OnApiKeyActionListener() {
            @Override
            public void onSelectKey(int position) {
                ApiKeyManager.setActiveIndex(TermuxActivity.this, position);
                if (rvApiKeys != null) {
                    refreshDialogData(tvStatus, (ApiKeyAdapter) rvApiKeys.getAdapter());
                }
            }

            @Override
            public void onDeleteKey(int position) {
                ApiKeyManager.removeApiKey(TermuxActivity.this, position);
                if (rvApiKeys != null) {
                    refreshDialogData(tvStatus, (ApiKeyAdapter) rvApiKeys.getAdapter());
                }
            }
        });

        if (rvApiKeys != null) {
            rvApiKeys.setAdapter(adapter);
            refreshDialogData(tvStatus, adapter);
        }

        if (btnAddKey != null) {
            btnAddKey.setOnClickListener(v -> {
                if (etNewKey == null) return;
                String newKey = etNewKey.getText().toString().trim();
                if (newKey.isEmpty()) {
                    Toast.makeText(this, "Masukkan API Key baru!", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean added = ApiKeyManager.addApiKey(this, newKey);
                if (added) {
                    etNewKey.setText("");
                    Toast.makeText(this, "API Key berhasil ditambahkan!", Toast.LENGTH_SHORT).show();
                    refreshDialogData(tvStatus, adapter);
                } else {
                    Toast.makeText(this, "API Key sudah ada atau tidak valid.", Toast.LENGTH_SHORT).show();
                }
            });
        }

        new AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Tutup", null)
            .show();
    }

    private void refreshDialogData(TextView tvStatus, ApiKeyAdapter adapter) {
        List<String> keys = ApiKeyManager.getApiKeys(this);
        int activeIndex = ApiKeyManager.getActiveIndex(this);
        if (adapter != null) {
            adapter.setKeys(keys, activeIndex);
        }

        if (tvStatus != null) {
            if (keys.isEmpty()) {
                tvStatus.setText("Belum ada API Key tersimpan.");
            } else {
                tvStatus.setText("Total: " + keys.size() + " API Key tersimpan (Aktif: Key #" + (activeIndex + 1) + ")");
            }
        }
    }

    @Override
    public void onStart() {
        super.onStart();

        Logger.logDebug(LOG_TAG, "onStart");

        if (mIsInvalidState) return;

        mIsVisible = true;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStart();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStart();

        if (mPreferences.isTerminalMarginAdjustmentEnabled())
            addTermuxActivityRootViewGlobalLayoutListener();

        registerTermuxActivityBroadcastReceiver();
    }

    @Override
    public void onResume() {
        super.onResume();

        Logger.logVerbose(LOG_TAG, "onResume");

        if (mIsInvalidState) return;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onResume();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onResume();

        // Check if a crash happened on last run of the app or if a plugin crashed and show a
        // notification with the crash details if it did
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG);

        mIsOnResumeAfterOnCreate = false;
    }

    @Override
    protected void onStop() {
        super.onStop();

        Logger.logDebug(LOG_TAG, "onStop");

        if (mIsInvalidState) return;

        mIsVisible = false;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStop();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStop();

        removeTermuxActivityRootViewGlobalLayoutListener();

        unregisterTermuxActivityBroadcastReceiver();
        getDrawer().closeDrawers();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        Logger.logDebug(LOG_TAG, "onDestroy");

        if (mIsInvalidState) return;

        if (mTermuxService != null) {
            // Do not leave service and session clients with references to activity.
            mTermuxService.unsetTermuxTerminalSessionClient();
            mTermuxService = null;
        }

        try {
            unbindService(this);
        } catch (Exception e) {
            // ignore.
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle savedInstanceState) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState");

        super.onSaveInstanceState(savedInstanceState);
        saveTerminalToolbarTextInput(savedInstanceState);
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true);
    }





    /**
     * Part of the {@link ServiceConnection} interface. The service is bound with
     * {@link #bindService(Intent, ServiceConnection, int)} in {@link #onCreate(Bundle)} which will cause a call to this
     * callback method.
     */
    @Override
    public void onServiceConnected(ComponentName componentName, IBinder service) {
        Logger.logDebug(LOG_TAG, "onServiceConnected");

        mTermuxService = ((TermuxService.LocalBinder) service).service;

        setTermuxSessionsListView();

        final Intent intent = getIntent();
        setIntent(null);

        if (mTermuxService.isTermuxSessionsEmpty()) {
            if (mIsVisible) {
                TermuxInstaller.setupBootstrapIfNeeded(TermuxActivity.this, () -> {
                    if (mTermuxService == null) return; // Activity might have been destroyed.
                    try {
                        boolean launchFailsafe = false;
                        if (intent != null && intent.getExtras() != null) {
                            launchFailsafe = intent.getExtras().getBoolean(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
                        }
                        mTermuxTerminalSessionActivityClient.addNewSession(launchFailsafe, null);
                    } catch (WindowManager.BadTokenException e) {
                        // Activity finished - ignore.
                    }
                });
            } else {
                // The service connected while not in foreground - just bail out.
                finishActivityIfNotFinishing();
            }
        } else {
            // If termux was started from launcher "New session" shortcut and activity is recreated,
            // then the original intent will be re-delivered, resulting in a new session being re-added
            // each time.
            if (!mIsActivityRecreated && intent != null && Intent.ACTION_RUN.equals(intent.getAction())) {
                // Android 7.1 app shortcut from res/xml/shortcuts.xml.
                boolean isFailSafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
                mTermuxTerminalSessionActivityClient.addNewSession(isFailSafe, null);
            } else {
                mTermuxTerminalSessionActivityClient.setCurrentSession(mTermuxTerminalSessionActivityClient.getCurrentStoredSessionOrLast());
            }
        }

        // Update the {@link TerminalSession} and {@link TerminalEmulator} clients.
        mTermuxService.setTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient);
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected");

        // Respect being stopped from the {@link TermuxService} notification action.
        finishActivityIfNotFinishing();
    }






    private void reloadProperties() {
        mProperties.loadTermuxPropertiesFromDisk();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadProperties();
    }



    private void setActivityTheme() {
        // Update NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());

        // Set activity night mode. If NightMode.SYSTEM is set, then android will automatically
        // trigger recreation of activity when uiMode/dark mode configuration is changed so that
        // day or night theme takes affect.
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);
    }

    private void setMargins() {
        RelativeLayout relativeLayout = findViewById(R.id.activity_termux_root_relative_layout);
        int marginHorizontal = mProperties.getTerminalMarginHorizontal();
        int marginVertical = mProperties.getTerminalMarginVertical();
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical);
    }



    public void addTermuxActivityRootViewGlobalLayoutListener() {
        getTermuxActivityRootView().getViewTreeObserver().addOnGlobalLayoutListener(getTermuxActivityRootView());
    }

    public void removeTermuxActivityRootViewGlobalLayoutListener() {
        if (getTermuxActivityRootView() != null)
            getTermuxActivityRootView().getViewTreeObserver().removeOnGlobalLayoutListener(getTermuxActivityRootView());
    }



    private void setTermuxTerminalViewAndClients() {
        // Set termux terminal view and session clients
        mTermuxTerminalSessionActivityClient = new TermuxTerminalSessionActivityClient(this);
        mTermuxTerminalViewClient = new TermuxTerminalViewClient(this, mTermuxTerminalSessionActivityClient);

        // Set termux terminal view
        mTerminalView = findViewById(R.id.terminal_view);
        mTerminalView.setTerminalViewClient(mTermuxTerminalViewClient);

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onCreate();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onCreate();
    }

    private void setTermuxSessionsListView() {
        ListView termuxSessionsListView = findViewById(R.id.terminal_sessions_list);
        mTermuxSessionListViewController = new TermuxSessionsListViewController(this, mTermuxService.getTermuxSessions());
        termuxSessionsListView.setAdapter(mTermuxSessionListViewController);
        termuxSessionsListView.setOnItemClickListener(mTermuxSessionListViewController);
        termuxSessionsListView.setOnItemLongClickListener(mTermuxSessionListViewController);
    }



    private void setTerminalToolbarView(Bundle savedInstanceState) {
        mTermuxTerminalExtraKeys = new TermuxTerminalExtraKeys(this, mTerminalView,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient);

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager != null) {
            terminalToolbarViewPager.setVisibility(View.GONE);

            ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
            if (layoutParams != null) {
                mTerminalToolbarDefaultHeight = layoutParams.height;
            }

            setTerminalToolbarHeight();

            String savedTextInput = null;
            if (savedInstanceState != null)
                savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT);

            terminalToolbarViewPager.setAdapter(new TerminalToolbarViewPager.PageAdapter(this, savedTextInput));
            terminalToolbarViewPager.addOnPageChangeListener(new TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager));
        }
    }

    private void setTerminalToolbarHeight() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        layoutParams.height = Math.round(mTerminalToolbarDefaultHeight *
            (mTermuxTerminalExtraKeys.getExtraKeysInfo() == null ? 0 : mTermuxTerminalExtraKeys.getExtraKeysInfo().getMatrix().length) *
            mProperties.getTerminalToolbarHeightScaleFactor());
        terminalToolbarViewPager.setLayoutParams(layoutParams);
    }

    public void toggleTerminalToolbar() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        final boolean showNow = mPreferences.toogleShowTerminalToolbar();
        Logger.showToast(this, (showNow ? getString(R.string.msg_enabling_terminal_toolbar) : getString(R.string.msg_disabling_terminal_toolbar)), true);
        terminalToolbarViewPager.setVisibility(showNow ? View.VISIBLE : View.GONE);
        if (showNow && isTerminalToolbarTextInputViewSelected()) {
            // Focus the text input view if just revealed.
            findViewById(R.id.terminal_toolbar_text_input).requestFocus();
        }
    }

    private void saveTerminalToolbarTextInput(Bundle savedInstanceState) {
        if (savedInstanceState == null) return;

        final EditText textInputView = findViewById(R.id.terminal_toolbar_text_input);
        if (textInputView != null) {
            String textInput = textInputView.getText().toString();
            if (!textInput.isEmpty()) savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput);
        }
    }



    private void setSettingsButtonView() {
        ImageButton settingsButton = findViewById(R.id.settings_button);
        settingsButton.setOnClickListener(v -> {
            ActivityUtils.startActivity(this, new Intent(this, SettingsActivity.class));
        });
    }

    private void setNewSessionButtonView() {
        View newSessionButton = findViewById(R.id.new_session_button);
        newSessionButton.setOnClickListener(v -> mTermuxTerminalSessionActivityClient.addNewSession(false, null));
        newSessionButton.setOnLongClickListener(v -> {
            TextInputDialogUtils.textInput(TermuxActivity.this, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, text -> mTermuxTerminalSessionActivityClient.addNewSession(false, text),
                R.string.action_new_session_failsafe, text -> mTermuxTerminalSessionActivityClient.addNewSession(true, text),
                -1, null, null);
            return true;
        });
    }

    private void setToggleKeyboardView() {
        findViewById(R.id.toggle_keyboard_button).setOnClickListener(v -> {
            mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
            getDrawer().closeDrawers();
        });

        findViewById(R.id.toggle_keyboard_button).setOnLongClickListener(v -> {
            toggleTerminalToolbar();
            return true;
        });
    }





    @SuppressLint("RtlHardcoded")
    @Override
    public void onBackPressed() {
        if (getDrawer().isDrawerOpen(Gravity.LEFT)) {
            getDrawer().closeDrawers();
        } else {
            super.onBackPressed();
            finishActivityIfNotFinishing();
        }
    }

    public void finishActivityIfNotFinishing() {
        // prevent duplicate calls to finish() if called from multiple places
        if (!TermuxActivity.this.isFinishing()) {
            finish();
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    public void showToast(String text, boolean longDuration) {
        if (text == null || text.isEmpty()) return;
        if (mLastToast != null) mLastToast.cancel();
        mLastToast = Toast.makeText(TermuxActivity.this, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        mLastToast.setGravity(Gravity.TOP, 0, 0);
        mLastToast.show();
    }



    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
        TerminalSession currentSession = getCurrentSession();
        if (currentSession == null) return;

        boolean autoFillEnabled = mTerminalView.isAutoFillEnabled();

        menu.add(Menu.NONE, CONTEXT_MENU_SELECT_URL_ID, Menu.NONE, R.string.action_select_url);
        menu.add(Menu.NONE, CONTEXT_MENU_SHARE_TRANSCRIPT_ID, Menu.NONE, R.string.action_share_transcript);
        if (!DataUtils.isNullOrEmpty(mTerminalView.getStoredSelectedText()))
            menu.add(Menu.NONE, CONTEXT_MENU_SHARE_SELECTED_TEXT, Menu.NONE, R.string.action_share_selected_text);
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_USERNAME, Menu.NONE, R.string.action_autofill_username);
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_PASSWORD, Menu.NONE, R.string.action_autofill_password);
        menu.add(Menu.NONE, CONTEXT_MENU_RESET_TERMINAL_ID, Menu.NONE, R.string.action_reset_terminal);
        menu.add(Menu.NONE, CONTEXT_MENU_KILL_PROCESS_ID, Menu.NONE, getResources().getString(R.string.action_kill_process, getCurrentSession().getPid())).setEnabled(currentSession.isRunning());
        menu.add(Menu.NONE, CONTEXT_MENU_STYLING_ID, Menu.NONE, R.string.action_style_terminal);
        menu.add(Menu.NONE, CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON, Menu.NONE, R.string.action_toggle_keep_screen_on).setCheckable(true).setChecked(mPreferences.shouldKeepScreenOn());
        menu.add(Menu.NONE, CONTEXT_MENU_HELP_ID, Menu.NONE, R.string.action_open_help);
        menu.add(Menu.NONE, CONTEXT_MENU_SETTINGS_ID, Menu.NONE, R.string.action_open_settings);
        menu.add(Menu.NONE, CONTEXT_MENU_REPORT_ID, Menu.NONE, R.string.action_report_issue);
    }

    /** Hook system menu to show context menu instead. */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        mTerminalView.showContextMenu();
        return false;
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        TerminalSession session = getCurrentSession();

        switch (item.getItemId()) {
            case CONTEXT_MENU_SELECT_URL_ID:
                mTermuxTerminalViewClient.showUrlSelection();
                return true;
            case CONTEXT_MENU_SHARE_TRANSCRIPT_ID:
                mTermuxTerminalViewClient.shareSessionTranscript();
                return true;
            case CONTEXT_MENU_SHARE_SELECTED_TEXT:
                mTermuxTerminalViewClient.shareSelectedText();
                return true;
            case CONTEXT_MENU_AUTOFILL_USERNAME:
                mTerminalView.requestAutoFillUsername();
                return true;
            case CONTEXT_MENU_AUTOFILL_PASSWORD:
                mTerminalView.requestAutoFillPassword();
                return true;
            case CONTEXT_MENU_RESET_TERMINAL_ID:
                onResetTerminalSession(session);
                return true;
            case CONTEXT_MENU_KILL_PROCESS_ID:
                showKillSessionDialog(session);
                return true;
            case CONTEXT_MENU_STYLING_ID:
                showStylingDialog();
                return true;
            case CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON:
                toggleKeepScreenOn();
                return true;
            case CONTEXT_MENU_HELP_ID:
                ActivityUtils.startActivity(this, new Intent(this, HelpActivity.class));
                return true;
            case CONTEXT_MENU_SETTINGS_ID:
                ActivityUtils.startActivity(this, new Intent(this, SettingsActivity.class));
                return true;
            case CONTEXT_MENU_REPORT_ID:
                mTermuxTerminalViewClient.reportIssueFromTranscript();
                return true;
            default:
                return super.onContextItemSelected(item);
        }
    }

    @Override
    public void onContextMenuClosed(Menu menu) {
        super.onContextMenuClosed(menu);
        // onContextMenuClosed() is triggered twice if back button is pressed to dismiss instead of tap for some reason
        mTerminalView.onContextMenuClosed(menu);
    }

    private void showKillSessionDialog(TerminalSession session) {
        if (session == null) return;

        final AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setIcon(android.R.drawable.ic_dialog_alert);
        b.setMessage(R.string.title_confirm_kill_process);
        b.setPositiveButton(android.R.string.yes, (dialog, id) -> {
            dialog.dismiss();
            session.finishIfRunning();
        });
        b.setNegativeButton(android.R.string.no, null);
        b.show();
    }

    private void onResetTerminalSession(TerminalSession session) {
        if (session != null) {
            session.reset();
            showToast(getResources().getString(R.string.msg_terminal_reset), true);

            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.onResetTerminalSession();
        }
    }

    private void showStylingDialog() {
        Intent stylingIntent = new Intent();
        stylingIntent.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME, TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_ACTIVITY_NAME);
        try {
            startActivity(stylingIntent);
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            // The startActivity() call is not documented to throw IllegalArgumentException.
            // However, crash reporting shows that it sometimes does, so catch it here.
            new AlertDialog.Builder(this).setMessage(getString(R.string.error_styling_not_installed))
                .setPositiveButton(R.string.action_styling_install,
                    (dialog, which) -> ActivityUtils.startActivity(this, new Intent(Intent.ACTION_VIEW, Uri.parse(TermuxConstants.TERMUX_STYLING_FDROID_PACKAGE_URL))))
                .setNegativeButton(android.R.string.cancel, null).show();
        }
    }
    private void toggleKeepScreenOn() {
        if (mTerminalView.getKeepScreenOn()) {
            mTerminalView.setKeepScreenOn(false);
            mPreferences.setKeepScreenOn(false);
        } else {
            mTerminalView.setKeepScreenOn(true);
            mPreferences.setKeepScreenOn(true);
        }
    }



    /**
     * For processes to access primary external storage (/sdcard, /storage/emulated/0, ~/storage/shared),
     * termux needs to be granted legacy WRITE_EXTERNAL_STORAGE or MANAGE_EXTERNAL_STORAGE permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    public void requestStoragePermission(boolean isPermissionCallback) {
        new Thread() {
            @Override
            public void run() {
                // Do not ask for permission again
                int requestCode = isPermissionCallback ? -1 : PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION;

                // If permission is granted, then also setup storage symlinks.
                if(PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    TermuxActivity.this, requestCode, !isPermissionCallback)) {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_granted_on_request));

                    TermuxInstaller.setupStorageSymlinks(TermuxActivity.this);
                } else {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_not_granted_on_request));
                }
            }
        }.start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Logger.logVerbose(LOG_TAG, "onActivityResult: requestCode: " + requestCode + ", resultCode: "  + resultCode + ", data: "  + IntentUtils.getIntentString(data));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        } else if (requestCode == REQUEST_CODE_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            handlePickedImage(data.getData());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Logger.logVerbose(LOG_TAG, "onRequestPermissionsResult: requestCode: " + requestCode + ", permissions: "  + Arrays.toString(permissions) + ", grantResults: "  + Arrays.toString(grantResults));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }



    public int getNavBarHeight() {
        return mNavBarHeight;
    }

    public TermuxActivityRootView getTermuxActivityRootView() {
        return mTermuxActivityRootView;
    }

    public View getTermuxActivityBottomSpaceView() {
        return mTermuxActivityBottomSpaceView;
    }

    public ExtraKeysView getExtraKeysView() {
        return mExtraKeysView;
    }

    public TermuxTerminalExtraKeys getTermuxTerminalExtraKeys() {
        return mTermuxTerminalExtraKeys;
    }

    public void setExtraKeysView(ExtraKeysView extraKeysView) {
        mExtraKeysView = extraKeysView;
    }

    public DrawerLayout getDrawer() {
        return (DrawerLayout) findViewById(R.id.drawer_layout);
    }


    public ViewPager getTerminalToolbarViewPager() {
        return (ViewPager) findViewById(R.id.terminal_toolbar_view_pager);
    }

    public float getTerminalToolbarDefaultHeight() {
        return mTerminalToolbarDefaultHeight;
    }

    public boolean isTerminalViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 0;
    }

    public boolean isTerminalToolbarTextInputViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 1;
    }


    public void termuxSessionListNotifyUpdated() {
        mTermuxSessionListViewController.notifyDataSetChanged();
    }

    public boolean isVisible() {
        return mIsVisible;
    }

    public boolean isOnResumeAfterOnCreate() {
        return mIsOnResumeAfterOnCreate;
    }

    public boolean isActivityRecreated() {
        return mIsActivityRecreated;
    }



    public TermuxService getTermuxService() {
        return mTermuxService;
    }

    public TerminalView getTerminalView() {
        return mTerminalView;
    }

    public TermuxTerminalViewClient getTermuxTerminalViewClient() {
        return mTermuxTerminalViewClient;
    }

    public TermuxTerminalSessionActivityClient getTermuxTerminalSessionClient() {
        return mTermuxTerminalSessionActivityClient;
    }

    @Nullable
    public TerminalSession getCurrentSession() {
        if (mTerminalView != null)
            return mTerminalView.getCurrentSession();
        else
            return null;
    }

    public TermuxAppSharedPreferences getPreferences() {
        return mPreferences;
    }

    public TermuxAppSharedProperties getProperties() {
        return mProperties;
    }




    public static void updateTermuxActivityStyling(Context context, boolean recreateActivity) {
        // Make sure that terminal styling is always applied.
        Intent stylingIntent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity);
        context.sendBroadcast(stylingIntent);
    }

    private void registerTermuxActivityBroadcastReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);

        registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter);
    }

    private void unregisterTermuxActivityBroadcastReceiver() {
        unregisterReceiver(mTermuxActivityBroadcastReceiver);
    }

    private void fixTermuxActivityBroadcastReceiverIntent(Intent intent) {
        if (intent == null) return;

        String extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
        if ("storage".equals(extraReloadStyle)) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
            intent.setAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);
        }
    }

    class TermuxActivityBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;

            if (mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent);

                switch (intent.getAction()) {
                    case TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH:
                        Logger.logDebug(LOG_TAG, "Received intent to notify app crash");
                        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG);
                        return;
                    case TERMUX_ACTIVITY.ACTION_RELOAD_STYLE:
                        Logger.logDebug(LOG_TAG, "Received intent to reload styling");
                        reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
                        return;
                    case TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS:
                        Logger.logDebug(LOG_TAG, "Received intent to request storage permissions");
                        requestStoragePermission(false);
                        return;
                    default:
                }
            }
        }
    }

    private void reloadActivityStyling(boolean recreateActivity) {
        if (mProperties != null) {
            reloadProperties();

            if (mExtraKeysView != null) {
                mExtraKeysView.setButtonTextAllCaps(mProperties.shouldExtraKeysTextBeAllCaps());
                mExtraKeysView.reload(mTermuxTerminalExtraKeys.getExtraKeysInfo(), mTerminalToolbarDefaultHeight);
            }

            // Update NightMode.APP_NIGHT_MODE
            TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());
        }

        setMargins();
        setTerminalToolbarHeight();

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onReloadActivityStyling();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadActivityStyling();

        // To change the activity and drawer theme, activity needs to be recreated.
        // It will destroy the activity, including all stored variables and views, and onCreate()
        // will be called again. Extra keys input text, terminal sessions and transcripts will be preserved.
        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity");
            TermuxActivity.this.recreate();
        }
    }



    public static void startTermuxActivity(@NonNull final Context context) {
        ActivityUtils.startActivity(context, newInstance(context));
    }

    public static Intent newInstance(@NonNull final Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

}
