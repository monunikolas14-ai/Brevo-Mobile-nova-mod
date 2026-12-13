package com.enrp.game.gui.hud;

import static com.enrp.game.core.Samp.activity;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.enrp.game.R;
import com.enrp.game.gui.util.FadingEdgeLayout;
import com.enrp.game.gui.util.Utils;
import com.enrp.launcher.storage.Storage1;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * ENDLESS: Brevo Mobile RP chat.
 *  - messages shown in boxes (or plain text, switch with the chat button in the input bar)
 *  - input bar: chat mode (RP / NRP / Faction / Department / Family / Action / Event / Attempt / Scream / Megaphone),
 *    input field, send, history up / down
 *  - own game keyboard (GameKeyboard), no Android keyboard
 */
@SuppressWarnings("ALL")
public class Chat implements GameKeyboard.Listener {

    native void SendChatButton(int buttonID);
    static native void SendChatMessage(byte str[]);
    native void toggleNativeKeyboard(boolean toggle);
    native void nativeToggleInputState(boolean toggle);
    native void clickHistoryButt(int buttId);
    static native void nativeSendCommand(byte cmd[]);
    static native void nativeSetGameKeyboardOpen(boolean open);

    // ---- chat modes (command must exist in the gamemode)
    static final String[] MODE_NAMES = {"RP", "NRP", "Faction", "Department", "Family",
                                        "Action", "Event", "Attempt", "Scream", "Megaphone"};
    static final String[] MODE_PREFIX = {"", "/b ", "/r ", "/d ", "/fam ",
                                         "/me ", "/do ", "/try ", "/s ", "/m "};
    private static final int MAX_INPUT = 120;

    // ENDLESS: command suggestions. Commands the player sends are learned automatically
    // (most used first), so server commands that are not listed here appear after the first use.
    private static final String[] BUILTIN_COMMANDS = {
            "/menu", "/gps", "/inv", "/anim", "/report", "/settings", "/donate", "/car", "/engine",
            "/lock", "/light", "/fammenu", "/fam", "/me", "/do", "/try", "/b", "/r", "/d", "/s", "/m",
            "/tab", "/promo", "/achievements", "/livepass", "/reconnect", "/lic", "/med", "/showpass",
            "/pts", "/hi", "/re", "/reoff", "/fpslimit", "/fpsinfo", "/fontsize", "/headmove",
            "/flip", "/vin", "/phone", "/sit", "/family", "/orgmenu", "/pay", "/time", "/help"
    };
    private static final String PREF_CMDS = "grx_chat_cmds";
    private static final int MAX_SUGGESTIONS = 15;
    private final java.util.LinkedHashMap<String, Integer> learnedCmds = new java.util.LinkedHashMap<>();
    private static final String KEY_PLAIN_STYLE = "grx_chat_plain_style";
    private static final String KEY_CHAT_MODE = "grx_chat_mode";

    private static final Charset CP1251 = Charset.forName("windows-1251");

    static Chat instance;

    ConstraintLayout chat_box;
    FadingEdgeLayout chatFadeBox;
    private RecyclerView chat;
    ChatAdapter adapter;
    ArrayList<Spanned> chat_lines = new ArrayList<>();

    private int chatFontSizePx = -1;       // -1 = size from chatline.xml
    private boolean plainStyle;

    private ImageView chatOpenButton;
    private LinearLayout inputBar;
    private TextView modeButton;
    private TextView inputView;
    private LinearLayout modeGrid;
    private final TextView[] modeViews = new TextView[MODE_NAMES.length];
    private GameKeyboard keyboard;
    private android.widget.HorizontalScrollView cmdSuggest;
    private LinearLayout cmdSuggestRow;
    private String lastSuggestKey = null;

    private final StringBuilder input = new StringBuilder();
    private int chatMode = 0;
    private boolean inputOpen = false;
    private boolean caretOn = true;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable caretBlink = new Runnable() {
        @Override public void run() {
            caretOn = !caretOn;
            refreshInput();
            if (inputOpen) handler.postDelayed(this, 500);
        }
    };

    // ENDLESS: the "TAP TO ENTER" bar hides by itself after 5 s without any touch / key.
    // A half-written message is kept and comes back the next time the chat is opened.
    private static final long AUTO_HIDE_MS = 5000;
    private final Runnable autoHide = () -> {
        if (inputOpen) closeInput(false);
    };

    private void touchActivity() {
        handler.removeCallbacks(autoHide);
        if (inputOpen) handler.postDelayed(autoHide, AUTO_HIDE_MS);
    }

    private final int scrollThreshold = 10;
    private float startY;

    public Chat() {
        instance = this;

        chat_box = activity.findViewById(R.id.chat_box);
        chat = activity.findViewById(R.id.chat);
        chatFadeBox = activity.findViewById(R.id.chat_fade_box);
        chatOpenButton = activity.findViewById(R.id.chat_open_button);
        inputBar = activity.findViewById(R.id.chat_input_bar);
        modeButton = activity.findViewById(R.id.chat_mode_button);
        inputView = activity.findViewById(R.id.chat_input);
        modeGrid = activity.findViewById(R.id.chat_mode_grid);
        cmdSuggest = activity.findViewById(R.id.chat_cmd_suggest);
        cmdSuggestRow = activity.findViewById(R.id.chat_cmd_suggest_row);
        loadLearnedCommands();

        plainStyle = Storage1.getBoolean(KEY_PLAIN_STYLE);
        chatMode = Storage1.getInt(KEY_CHAT_MODE);
        if (chatMode < 0 || chatMode >= MODE_NAMES.length) chatMode = 0;

        Storage1.setInt("defaultChatHeight", chatFadeBox.getMinimumHeight());
        int height = Storage1.getInt("chatHeight");
        if (height > 100) {
            ViewGroup.LayoutParams lp = chatFadeBox.getLayoutParams();
            lp.height = height;
            chatFadeBox.setLayoutParams(lp);
        }

        LinearLayoutManager lm = new LinearLayoutManager(activity);
        lm.setStackFromEnd(true);
        chat.setLayoutManager(lm);
        chat.setVerticalScrollBarEnabled(false);
        chat.setItemAnimator(null);

        chat.setOnTouchListener((v, event) -> {
            int action = event.getAction();
            if (action == MotionEvent.ACTION_DOWN) {
                startY = event.getY();
                return false;
            }
            if (action == MotionEvent.ACTION_UP && Math.abs(event.getY() - startY) <= scrollThreshold) {
                ClickChatj();
                return true;
            }
            return false;
        });

        adapter = new ChatAdapter(activity, chat_lines);
        chat.setAdapter(adapter);

        setupInputBar();
        setupKeyboard();
    }

    // ------------------------------------------------------------------ setup
    private void setupInputBar() {
        chatOpenButton.setOnClickListener(v -> openInput());
        inputView.setOnClickListener(v -> {
            touchActivity();
            if (keyboard != null && keyboard.getVisibility() != View.VISIBLE) showKeyboard();
        });

        activity.findViewById(R.id.chat_send_button).setOnClickListener(v -> onKeySend());
        activity.findViewById(R.id.chat_history_up).setOnClickListener(v -> history(true));
        activity.findViewById(R.id.chat_history_down).setOnClickListener(v -> history(false));

        // chat button in the bar: switch boxed <-> plain messages
        activity.findViewById(R.id.chat_style_button).setOnClickListener(v -> {
            touchActivity();
            plainStyle = !plainStyle;
            Storage1.setBoolean(KEY_PLAIN_STYLE, plainStyle);
            adapter.notifyDataSetChanged();
        });

        modeButton.setOnClickListener(v -> toggleModeGrid());

        LinearLayout row1 = activity.findViewById(R.id.chat_mode_row_1);
        LinearLayout row2 = activity.findViewById(R.id.chat_mode_row_2);
        for (int i = 0; i < MODE_NAMES.length; i++) {
            final int mode = i;
            TextView tv = new TextView(activity);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            int m = dp(2);
            lp.setMargins(m, m, m, m);
            tv.setLayoutParams(lp);
            tv.setGravity(Gravity.CENTER);
            tv.setText(MODE_NAMES[i]);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, inputView.getTextSize());
            tv.setTypeface(inputView.getTypeface());
            tv.setIncludeFontPadding(false);
            tv.setSingleLine(true);
            tv.setOnClickListener(v -> {
                touchActivity();
                setMode(mode);
                modeGrid.setVisibility(View.GONE);
                updateModeButton();
            });
            modeViews[i] = tv;
            (i < 5 ? row1 : row2).addView(tv);
        }
        setMode(chatMode);
    }

    private void setupKeyboard() {
        FrameLayout root = activity.findViewById(R.id.ui_layout);
        if (root == null) return;
        keyboard = new GameKeyboard(activity, this);
        int h = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.46f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h);
        lp.gravity = Gravity.BOTTOM;
        keyboard.setLayoutParams(lp);
        keyboard.setVisibility(View.GONE);
        root.addView(keyboard);

        // ENDLESS: emoji strip above the game keyboard (Fluent 3D, sent as :codes:)
        emojiStrip = new android.widget.HorizontalScrollView(activity);
        emojiStrip.setHorizontalScrollBarEnabled(false);
        emojiStrip.setBackgroundResource(R.drawable.grx_keyboard_bg);
        android.widget.LinearLayout row = new android.widget.LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        emojiStrip.addView(row);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        elp.gravity = Gravity.BOTTOM;
        elp.bottomMargin = h;
        emojiStrip.setLayoutParams(elp);
        emojiStrip.setVisibility(View.GONE);
        root.addView(emojiStrip);
        emojiRow = row;
    }

    private android.widget.HorizontalScrollView emojiStrip;
    private android.widget.LinearLayout emojiRow;

    private void fillEmojiStrip() {
        if (emojiRow == null || emojiRow.getChildCount() > 0) return;
        for (String e : com.enrp.game.gui.endless.Emoji.pickerList()) {
            TextView tv = new TextView(activity);
            tv.setText(com.enrp.game.gui.endless.Emoji.process(e));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
            tv.setPadding(dp(8), 0, dp(8), 0);
            tv.setOnClickListener(v -> onKeyText(e));
            emojiRow.addView(tv);
        }
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, activity.getResources().getDisplayMetrics());
    }

    // ------------------------------------------------------------------ modes
    private void setMode(int mode) {
        chatMode = mode;
        Storage1.setInt(KEY_CHAT_MODE, mode);
        for (int i = 0; i < modeViews.length; i++) {
            TextView tv = modeViews[i];
            if (tv == null) continue;
            if (i == mode) {
                tv.setBackgroundResource(R.drawable.grx_glass_rect_selected);
                tv.setTextColor(Color.parseColor("#FF101218"));
            } else {
                tv.setBackground(null);
                tv.setTextColor(Color.WHITE);
            }
        }
        updateModeButton();
    }

    private void updateModeButton() {
        boolean open = modeGrid != null && modeGrid.getVisibility() == View.VISIBLE;
        String name = MODE_NAMES[chatMode];
        if (name.length() > 6) name = name.substring(0, 5) + ".";
        modeButton.setText(name + (open ? "  ▼" : "  ▲"));
    }

    private void toggleModeGrid() {
        touchActivity();
        modeGrid.setVisibility(modeGrid.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        updateModeButton();
        updateSuggestions();
    }

    // ------------------------------------------------------------------ input
    private void openInput() {
        activity.runOnUiThread(() -> {
            if (inputOpen) { showKeyboard(); touchActivity(); return; }
            inputOpen = true;
            inputBar.setVisibility(View.VISIBLE);
            chatOpenButton.setVisibility(View.GONE);
            modeGrid.setVisibility(View.GONE);
            updateModeButton();
            showKeyboard();
            handler.removeCallbacks(caretBlink);
            handler.post(caretBlink);
            refreshInput();
            touchActivity();
        });
    }

    private void showKeyboard() {
        if (keyboard == null) return;
        keyboard.reset();
        keyboard.setVisibility(View.VISIBLE);
        keyboard.bringToFront();
        if (emojiStrip != null && com.enrp.game.gui.endless.Emoji.INSTANCE.getReady()) {
            fillEmojiStrip();
            emojiStrip.setVisibility(View.VISIBLE);
            emojiStrip.bringToFront();
        }
        try { nativeSetGameKeyboardOpen(true); } catch (UnsatisfiedLinkError ignored) {}
    }

    private void hideKeyboard() {
        if (keyboard != null) keyboard.setVisibility(View.GONE);
        if (emojiStrip != null) emojiStrip.setVisibility(View.GONE);
        try { nativeSetGameKeyboardOpen(false); } catch (UnsatisfiedLinkError ignored) {}
    }

    public void closeInput() {
        closeInput(true);
    }

    void closeInput(boolean clearText) {
        activity.runOnUiThread(() -> {
            inputOpen = false;
            handler.removeCallbacks(caretBlink);
            handler.removeCallbacks(autoHide);
            hideKeyboard();
            inputBar.setVisibility(View.GONE);
            modeGrid.setVisibility(View.GONE);
            chatOpenButton.setVisibility(View.VISIBLE);
            if (clearText) input.setLength(0);
            refreshInput();
        });
    }

    private void refreshInput() {
        if (input.length() == 0 && !inputOpen) {
            inputView.setText("");
            updateSuggestions();
            return;
        }
        inputView.setText(com.enrp.game.gui.endless.Emoji.process(inputOpen ? input + (caretOn ? "|" : " ") : input.toString()));
        updateSuggestions();
    }

    private void history(boolean up) {
        touchActivity();
        try { clickHistoryButt(up ? 1 : 0); } catch (UnsatisfiedLinkError ignored) {}
    }

    @Override public void onKeyText(String text) {
        touchActivity();
        if (input.length() + text.length() > MAX_INPUT) return;
        input.append(text);
        caretOn = true;
        refreshInput();
    }

    @Override public void onKeyBackspace() {
        touchActivity();
        com.enrp.game.gui.endless.Emoji.deleteLast(input); // ENDLESS: removes a whole emoji
        caretOn = true;
        refreshInput();
    }

    @Override public void onKeyHide() {
        if (input.length() == 0) closeInput();
        else { hideKeyboard(); touchActivity(); }
    }

    @Override public void onKeySend() {
        String text = input.toString().trim();
        if (!text.isEmpty()) {
            String msg = text.startsWith("/") ? text : MODE_PREFIX[chatMode] + text;
            if (text.startsWith("/")) learnCommand(text);
            try {
                SendChatButton(-1); // no old /me /do /try prefix from the native keyboard
            } catch (UnsatisfiedLinkError ignored) {}
            msg = com.enrp.game.gui.endless.Emoji.toCodes(msg); // ENDLESS: emoji travel as :codes:
            SendChatMessage(msg.getBytes(CP1251));
        }
        closeInput();
    }

    /** send a command from any HUD button, e.g. Chat.sendCommand("/menu") */
    public static void sendCommand(String cmd) {
        if (cmd == null || cmd.isEmpty()) return;
        try {
            nativeSendCommand(cmd.getBytes(CP1251));
        } catch (UnsatisfiedLinkError e) {
            SendChatMessage(cmd.getBytes(CP1251));
        }
    }

    // ------------------------------------------------------------------ command suggestions
    private android.content.SharedPreferences prefs() {
        return activity.getSharedPreferences(Storage1.STORAGE_NAME, Context.MODE_PRIVATE);
    }

    private void loadLearnedCommands() {
        learnedCmds.clear();
        try {
            String raw = prefs().getString(PREF_CMDS, "");
            if (raw == null || raw.isEmpty()) return;
            for (String part : raw.split(";")) {
                int eq = part.lastIndexOf('=');
                if (eq <= 1) continue;
                try { learnedCmds.put(part.substring(0, eq), Integer.parseInt(part.substring(eq + 1))); }
                catch (NumberFormatException ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private void learnCommand(String text) {
        int sp = text.indexOf(' ');
        String cmd = (sp > 0 ? text.substring(0, sp) : text).toLowerCase(java.util.Locale.ROOT);
        if (cmd.length() < 2 || cmd.length() > 32 || cmd.indexOf(';') >= 0 || cmd.indexOf('=') >= 0) return;
        Integer n = learnedCmds.get(cmd);
        learnedCmds.put(cmd, n == null ? 1 : n + 1);
        // keep the 60 most used
        List<java.util.Map.Entry<String, Integer>> list = new ArrayList<>(learnedCmds.entrySet());
        java.util.Collections.sort(list, (a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        learnedCmds.clear();
        for (int i = 0; i < list.size() && i < 60; i++) {
            java.util.Map.Entry<String, Integer> e = list.get(i);
            learnedCmds.put(e.getKey(), e.getValue());
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        try { prefs().edit().putString(PREF_CMDS, sb.toString()).apply(); } catch (Exception ignored) {}
    }

    /** "/se" -> matching commands: the player's most used first, then the built-in list */
    private List<String> findCommands(String prefix) {
        List<String> out = new ArrayList<>();
        List<java.util.Map.Entry<String, Integer>> learned = new ArrayList<>(learnedCmds.entrySet());
        java.util.Collections.sort(learned, (a, b) -> b.getValue() - a.getValue());
        for (java.util.Map.Entry<String, Integer> e : learned) {
            String c = e.getKey();
            if (c.startsWith(prefix) && !c.equals(prefix) && !out.contains(c)) out.add(c);
        }
        List<String> builtin = new ArrayList<>();
        for (String c : BUILTIN_COMMANDS) {
            if (c.startsWith(prefix) && !c.equals(prefix) && !out.contains(c) && !builtin.contains(c)) builtin.add(c);
        }
        java.util.Collections.sort(builtin, (a, b) -> a.length() != b.length() ? a.length() - b.length() : a.compareTo(b));
        out.addAll(builtin);
        return out.size() > MAX_SUGGESTIONS ? out.subList(0, MAX_SUGGESTIONS) : out;
    }

    private void updateSuggestions() {
        if (cmdSuggest == null || cmdSuggestRow == null) return;
        String text = input.toString();
        boolean typingCommand = inputOpen && text.startsWith("/") && text.indexOf(' ') < 0
                && (modeGrid == null || modeGrid.getVisibility() != View.VISIBLE);
        String prefix = typingCommand ? text.toLowerCase(java.util.Locale.ROOT) : null;
        if (prefix != null && prefix.equals(lastSuggestKey)) return; // caret blink: nothing changed
        lastSuggestKey = prefix;
        if (prefix == null) { cmdSuggest.setVisibility(View.GONE); return; }

        List<String> found = findCommands(prefix);
        cmdSuggestRow.removeAllViews();
        if (found.isEmpty()) { cmdSuggest.setVisibility(View.GONE); return; }
        for (String cmd : found) cmdSuggestRow.addView(suggestionChip(cmd, prefix.length()));
        cmdSuggest.setVisibility(View.VISIBLE);
        cmdSuggest.scrollTo(0, 0);
    }

    private TextView suggestionChip(String cmd, int matched) {
        TextView tv = new TextView(activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.setMarginEnd(dp(4));
        tv.setLayoutParams(lp);
        tv.setBackgroundResource(R.drawable.grx_glass_rect);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(10), 0, dp(10), 0);
        tv.setTextColor(Color.parseColor("#B3FFFFFF"));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, inputView.getTextSize());
        tv.setTypeface(inputView.getTypeface());
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        // typed part dim, the rest of the command white
        android.text.SpannableString sp = new android.text.SpannableString(cmd);
        sp.setSpan(new ForegroundColorSpan(Color.WHITE), Math.min(matched, cmd.length()), cmd.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(sp);
        tv.setOnClickListener(v -> {
            touchActivity();
            input.setLength(0);
            input.append(cmd).append(' ');
            caretOn = true;
            refreshInput(); // the space hides the suggestions
        });
        return tv;
    }

    // ------------------------------------------------------------------ called from native
    public void AddChatMessage(String msg) {
        adapter.addItem(msg);
    }

    public void ChangeChatFontSize(int size) {
        activity.runOnUiThread(() -> {
            // the old client used tiny pixel sizes (15): keep the layout size for those
            chatFontSizePx = (size >= 20) ? size : -1;
            adapter.notifyDataSetChanged();
        });
    }

    /** history text from the native keyboard history (CHUD::SetChatInput) */
    public void AddToChatInput(String msg) {
        activity.runOnUiThread(() -> {
            input.setLength(0);
            if (msg != null) input.append(msg.length() > MAX_INPUT ? msg.substring(0, MAX_INPUT) : msg);
            refreshInput();
            touchActivity();
        });
    }

    /** Called from native (CHUD::ToggleChat): show / hide the whole chat box. */
    public void ToggleChat(boolean toggle) {
        activity.runOnUiThread(() -> {
            if (chat_box != null) chat_box.setVisibility(toggle ? View.VISIBLE : View.GONE);
            if (!toggle && inputOpen) closeInput();
        });
    }

    public void ToggleChatInput(boolean toggle) {
        if (toggle) openInput();
        else if (inputOpen) closeInput();
    }

    public void ClickChatj() {
        openInput();
    }

    public void setKeyboardState(boolean open) {
        // kept for native compatibility
    }

    boolean isInputOpen() { return inputOpen; }

    // ------------------------------------------------------------------ adapter
    public class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.ViewHolder> {

        private final LayoutInflater inflater;
        private final List<Spanned> chat_lines;
        private final List<Integer> accents = new ArrayList<>();

        ChatAdapter(Context context, List<Spanned> chat_lines) {
            this.chat_lines = chat_lines;
            this.inflater = LayoutInflater.from(context);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = inflater.inflate(R.layout.chatline, parent, false);
            view.setOnClickListener(v -> ClickChatj());
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Spanned line = chat_lines.get(position);
            if (chatFontSizePx > 0) holder.text.setTextSize(TypedValue.COMPLEX_UNIT_PX, chatFontSizePx);
            else holder.text.setTextSize(TypedValue.COMPLEX_UNIT_PX, holder.defaultSize);
            holder.text.setText(com.enrp.game.gui.endless.Emoji.process(line)); // ENDLESS: Fluent 3D emoji

            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) holder.container.getLayoutParams();
            // ENDLESS: empty lines (servers send " " to clear the chat) get no box, otherwise they show
            // as a stack of small grey bars next to the radar
            boolean blank = line == null || line.toString().trim().isEmpty();
            if (plainStyle || blank) {
                holder.container.setBackground(null);
                holder.accent.setVisibility(View.GONE);
                lp.bottomMargin = 0;
            } else {
                holder.container.setBackgroundResource(R.drawable.grx_chat_line_box);
                holder.accent.setVisibility(View.VISIBLE);
                int color = position < accents.size() ? accents.get(position) : Color.WHITE;
                holder.accent.setBackgroundColor(color);
                lp.bottomMargin = dp(2);
            }
            holder.container.setLayoutParams(lp);
        }

        @Override
        public int getItemCount() {
            return chat_lines.size();
        }

        public List<Spanned> getItems() {
            return chat_lines;
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            final TextView text;
            final View container;
            final View accent;
            final float defaultSize;

            ViewHolder(View itemView) {
                super(itemView);
                text = itemView.findViewById(R.id.text);
                container = itemView.findViewById(R.id.chat_line_container);
                accent = itemView.findViewById(R.id.chat_line_accent);
                defaultSize = text.getTextSize();
            }
        }

        private int firstColor(Spanned s) {
            try {
                ForegroundColorSpan[] spans = s.getSpans(0, s.length(), ForegroundColorSpan.class);
                if (spans != null && spans.length > 0) {
                    int best = spans[0].getForegroundColor();
                    int bestStart = s.getSpanStart(spans[0]);
                    for (ForegroundColorSpan sp : spans) {
                        int st = s.getSpanStart(sp);
                        if (st < bestStart) { bestStart = st; best = sp.getForegroundColor(); }
                    }
                    return best | 0xFF000000;
                }
            } catch (Exception ignored) {}
            return Color.WHITE;
        }

        public void addItem(String item) {
            activity.runOnUiThread(() -> {
                if (this.chat_lines.size() > 40) {
                    this.chat_lines.remove(0);
                    if (!accents.isEmpty()) accents.remove(0);
                    notifyItemRemoved(0);
                }

                Spanned spanned = Utils.transfromColors(item);
                this.chat_lines.add(spanned);
                accents.add(firstColor(spanned));
                int lastIndex = this.chat_lines.size() - 1;
                notifyItemInserted(lastIndex);

                if (chat.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                    chat.scrollToPosition(lastIndex);
                }
            });
        }
    }
}
