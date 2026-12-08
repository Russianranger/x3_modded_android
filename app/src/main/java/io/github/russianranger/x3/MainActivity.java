package io.github.russianranger.x3;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

/**
 * Launcher (0.1.15): three pages, Play, Options and Setup, all reachable with a gamepad.
 * D-pad moves focus (a ring shows where), A selects, B goes back to Play (or leaves from there),
 * L1/R1 switch pages and Start plays or resumes. Touch works as before.
 */
public final class MainActivity extends Activity {
    private static final int PICK_GAME=1,PICK_RUNTIME=2,EXPORT_LOGS=3;
    private static final int ACCENT=0xff4cc2ff,TEXT=0xffe6edf3,MUTED=0xff8b98a8,BODY=0xffc9d4df,CARD=0xff111a25,BUTTON=0xff1d2b3b;
    static final List<String> HUD_MODES=Arrays.asList("Off","FPS","Full"),OVERLAY_MODES=Arrays.asList("Off","FPS","Detailed"),
        GPU_MODES=Arrays.asList("Automatic","System memory","Tile memory (GMEM)"),
        RESAMPLERS=Arrays.asList("Efficient (16-tap)","Wine (66-tap)"),
        BOX64_BUILDS=Arrays.asList("December 2026","0.4.4 (TRASC's)");
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private AppPaths paths;
    private GameRuntime runtime;
    private SharedPreferences prefs;
    private TextView statusView,runtimeView,gameView,readinessView,summaryView;
    private Spinner program,resolution,renderer,turnip,dxvk,fps,presentation,cpu,dxvkHud,perfOverlay,gpuMode,resampler,box64;
    private EditText arguments;
    private CheckBox profileGame,audio,secondScreen,diagnostics,soundDiagnostics,skipArchives,passthrough,performanceHints,panelStats,panelAnimation;
    private Button mediaButton,playButton,stopButton,setupShortcut,cancel;private JSONObject mediaManifest;
    private final List<Button> tabButtons=new ArrayList<>();
    private final List<ScrollView> pages=new ArrayList<>();
    private int tab;
    private volatile boolean operationRunning,cancelRequested;
    private volatile String operationStatus="";
    private ControllerManager controller;
    private final Runnable tick=new Runnable(){@Override public void run(){refresh();handler.postDelayed(this,1000);}};

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        paths=new AppPaths(this);runtime=GameRuntime.get(this);prefs=getSharedPreferences("launch",MODE_PRIVATE);
        try{paths.ensure();}catch(IOException e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},9);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff070b10);
        root.setPadding(dp(20),dp(12),dp(20),dp(8));

        LinearLayout header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles=new LinearLayout(this);titles.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(this);title.setText("X3: Albion Prelude");title.setTextSize(22);title.setTextColor(TEXT);title.setTypeface(Typeface.DEFAULT_BOLD);titles.addView(title);
        TextView subtitle=new TextView(this);subtitle.setText("LxXRM · X3 Modded "+BuildConfig.VERSION_NAME);subtitle.setTextSize(12);subtitle.setTextColor(MUTED);titles.addView(subtitle);
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));
        for(int i=0;i<3;i++){
            final int index=i;
            Button b=focusRing(new Button(this));b.setText(new String[]{"Play","Options","Setup"}[i]);b.setAllCaps(false);b.setTextSize(15);b.setOnClickListener(v->showTab(index,false));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(120),dp(44));p.leftMargin=dp(8);header.addView(b,p);tabButtons.add(b);
        }
        root.addView(header);
        statusView=new TextView(this);statusView.setTextColor(ACCENT);statusView.setTextSize(13);statusView.setPadding(0,dp(6),0,dp(2));root.addView(statusView);

        FrameLayout content=new FrameLayout(this);
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout play=page(content),options=page(content),setup=page(content);

        // --- Play ---
        LinearLayout hero=card(play,null);
        readinessView=text(hero,"",BODY,15);
        LinearLayout heroRow=row(hero);
        playButton=button(heroRow,"▶  Play X3",v->playOrResume());
        playButton.setTextSize(18);playButton.setLayoutParams(sized(dp(220),dp(60)));playButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),shape(0xff1f6f9f,12),null));
        playButton.setFocusedByDefault(true);   // the first D-pad press lands here
        stopButton=button(heroRow,"Stop game",v->operation("Stopping game",()->runtime.stop()));
        setupShortcut=button(heroRow,"Go to Setup",v->showTab(2,true));
        summaryView=text(hero,"",MUTED,13);
        LinearLayout launchCard=card(play,"Program");
        label(launchCard,"X3AP.exe plays the game. SETUP.bat or another tool from the game folder runs in Wine instead.");
        program=spinner(launchCard,Collections.singletonList("X3AP.exe"));
        label(launchCard,"Arguments (-skipintro skips the intro movies)");
        arguments=focusRing(new EditText(this));arguments.setSingleLine(true);arguments.setTextColor(TEXT);arguments.setText(prefs.getString("arguments","-skipintro"));launchCard.addView(arguments);
        LinearLayout tips=card(play,"Before you fly");
        text(tips,"The app runs within the clocks your power mode or governor settings (ClusterTune and the like) allow and never raises them. "
            +"Back returns here from the game without stopping it; in game, hold Select for the controller help and use the gear "
            +"(or the controller's menu binding) for the game menu.",BODY,13);

        // --- Options ---
        LinearLayout display=card(options,"Display");
        label(display,"Resolution");resolution=spinner(display,GameRuntime.RESOLUTIONS);
        label(display,"Display updates per second");fps=spinner(display,Arrays.asList("60","30"));
        label(display,"Display path (native surface: frames straight to the screen; RFB: the X server encodes them)");
        presentation=spinner(display,Arrays.asList("Native surface","RFB"));
        label(display,"Performance overlay, top left (FPS, clocks, GPU load). Shown or hidden in game from the game menu at any time");
        perfOverlay=spinner(display,OVERLAY_MODES);
        label(display,"DXVK's own HUD, drawn into the game at top left. Fixed for the session: it cannot be toggled in game");
        dxvkHud=spinner(display,HUD_MODES);
        LinearLayout screen2=card(options,"Second screen (AYN Thor)");
        secondScreen=check(screen2,"Companion panel on the second screen: X3 hotkeys, a touchpad for the mouse and live stats",prefs.getBoolean("second_screen",false));
        text(screen2,"Uses the Thor's lower screen while X3 runs on the top one, and can be switched in game from the game menu. "
            +"Without a second screen nothing changes.",MUTED,12);
        panelStats=check(screen2,"CPU and GPU stats at the top of the panel (its STATS key switches them too)",prefs.getBoolean("panel_stats",true));
        panelAnimation=check(screen2,"Animated circuit-board background (redraws up to 20 times a second while the panel shows)",
            prefs.getBoolean("panel_animation",true));
        LinearLayout graphics=card(options,"Graphics");
        label(graphics,"Renderer");renderer=spinner(graphics,Arrays.asList("Turnip + DXVK (Adreno GPU)","Software (WineD3D, slow)"));
        label(graphics,"Turnip driver");turnip=spinner(graphics,Arrays.asList("26.0.0","24.3.4"));
        label(graphics,"DXVK. 2.5.3 is the default and the one that works on the Thor. 2.7.1 and 3.1.1 (experiments) both crashed "
            +"inside the Turnip driver; they now run with Box64's strict memory ordering, which costs CPU, and log where they fail");
        dxvk=spinner(graphics,Arrays.asList("2.5.3","2.7.1","3.1.1"));
        label(graphics,"GPU rendering mode (Turnip). Automatic picks per render pass; the other two force one way, for comparing frame rates");
        gpuMode=spinner(graphics,GPU_MODES);
        LinearLayout cpuCard=card(options,"CPU emulation");
        label(cpuCard,"fast is the default. fastest drops x86 memory ordering (back to fast if X3 hangs); balanced and accurate are slower and safer");
        cpu=spinner(cpuCard,Arrays.asList("fast","fastest","balanced","accurate"));
        label(cpuCard,"Box64 build. December 2026 (default) is upstream with the same X3 fix: 44 fps against 38 in the Thor test. "
            +"0.4.4 is TRASC's, the fallback. Each keeps its own translated-code cache, so the first launch on a switch loads slower");
        box64=spinner(cpuCard,BOX64_BUILDS);
        LinearLayout power=card(options,"Power and clocks");
        text(power,"CPU and GPU limits stay as your power mode or governor settings (ClusterTune and the like) set them. "
            +"The performance overlay shows the clocks and their ceiling live.",MUTED,12);
        performanceHints=check(power,"Android performance hints for X3's main thread. Off by default: Android may then clock the "
            +"thread up sooner, within your limits, for more power and heat",prefs.getBoolean("performance_hints",false));
        LinearLayout controls=card(options,"Sound and controls");
        audio=check(controls,"Sound",prefs.getBoolean("audio",true));
        label(controls,"Sound resampling (X3's 44.1 kHz sounds to the 48 kHz output). Efficient: a 16-tap filter, about a third of the "
            +"mixer's CPU time; Wine: Wine's own 66-tap filter");
        resampler=spinner(controls,RESAMPLERS);
        passthrough=check(controls,"Let X3 also read the gamepad itself (XInput). Off: only the app's layered controls reach the game",
            prefs.getBoolean("controller_passthrough",false));
        LinearLayout controlsRow=row(controls);
        button(controlsRow,"Controller mappings",v->{controller.capture(false);new ControllerDialog(this,controller,()->{}).show();});
        button(controlsRow,"Reset controls to X3 default",v->{try{controller.resetToDefault();Toast.makeText(this,"X3 + LxXRM default restored",Toast.LENGTH_SHORT).show();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}});
        LinearLayout diag=card(options,"Diagnostics (next launch only)");
        diagnostics=check(diag,"Verbose Wine logging (slower)",prefs.getBoolean("diagnostic_logging",false));
        soundDiagnostics=check(diag,"Media diagnostics (much slower: traces every sound and video call)",prefs.getBoolean("sound_diagnostics",false));
        profileGame=check(diag,"Profile X3's main thread: where loading and play spend their time (x3-profile.log; slows X3 a little, and logs by how much)",
            prefs.getBoolean("profile_main_thread",false));

        // --- Setup ---
        LinearLayout runtimeCard=card(setup,"Runtime");
        runtimeView=text(runtimeCard,"",BODY,14);
        LinearLayout runtimeRow=row(runtimeCard);
        button(runtimeRow,"Download runtime (338 MB)",v->operation("Runtime download",()->RuntimeInstaller.installOnline(paths,this::progress)));
        button(runtimeRow,"Install from file…",v->pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK_RUNTIME));
        mediaManifest=MediaAddon.manifest(this);
        LinearLayout mediaRow=row(runtimeCard);
        mediaButton=button(mediaRow,mediaManifest==null?"Media add-on unavailable in this build":"Download media add-on ("+MediaAddon.size(mediaManifest)+")",
            v->operation("Media add-on",()->MediaAddon.install(this,paths,this::progress)));
        LinearLayout gameCard=card(setup,"Game files");
        gameView=text(gameCard,"",BODY,14);
        LinearLayout gameRow=row(gameCard);
        button(gameRow,"Import X3 folder…",v->pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_GAME));
        button(gameRow,"Sync changed files",v->sync());
        cancel=button(gameRow,"Cancel",v->{cancelRequested=true;operationStatus="Cancelling…";});
        skipArchives=check(gameCard,"Leave out LxXRM installer archives (_DOWNLOADS folders, not needed once the mod is applied)",
            prefs.getBoolean("skip_installer_archives",true));
        skipArchives.setOnCheckedChangeListener((b,on)->prefs.edit().putBoolean("skip_installer_archives",on).apply());
        LinearLayout tools=card(setup,"Maintenance");
        LinearLayout toolsRow=row(tools);
        button(toolsRow,"Export logs…",v->pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE,"x3-logs-"+System.currentTimeMillis()+".zip"),EXPORT_LOGS));
        button(toolsRow,"Reset Wine prefix",v->new AlertDialog.Builder(this).setTitle("Reset the Wine prefix?")
            .setMessage("The current prefix is moved to a backup folder inside the app, not deleted, and the next launch builds a fresh one. X3 saves and settings (Documents/Egosoft) are kept: they are stored outside the prefix.")
            .setPositiveButton("Reset",(d,w)->operation("Resetting prefix",()->{File b=runtime.resetPrefix();operationStatus=b==null?"No prefix yet":"Prefix moved to "+b.getName();}))
            .setNegativeButton("Cancel",null).show());
        text(tools,"Untick EAX in X3's launcher window (the most likely cause of silent audio under Wine). Saves and settings live in app storage, "
            +"apart from the prefix and the runtime. The first launch builds the Wine prefix and shader caches, so it is slower than later ones.",MUTED,12);

        TextView footer=new TextView(this);footer.setText("Ⓐ select   Ⓑ back   L1 / R1 switch page   Start play");footer.setTextColor(MUTED);footer.setTextSize(12);
        footer.setGravity(Gravity.CENTER);footer.setPadding(0,dp(4),0,0);root.addView(footer);

        select(resolution,prefs.getString("resolution","1280x720"));select(renderer,prefs.getString("renderer_label","Turnip + DXVK (Adreno GPU)"));
        select(turnip,prefs.getString("turnip_driver","26.0.0"));select(dxvk,prefs.getString("dxvk_version_v2","2.5.3"));
        select(fps,prefs.getString("display_fps","60"));select(presentation,prefs.getString("presentation","Native surface"));select(cpu,prefs.getString("cpu_profile_v3","fast").replace("lean","fastest"));   // lean (0.1.18) hung X3: fastest is the nearest
        select(perfOverlay,prefs.getString("perf_overlay","FPS"));select(dxvkHud,prefs.getString("dxvk_hud_mode","Off"));select(gpuMode,prefs.getString("gpu_mode","Automatic"));
        select(resampler,prefs.getString("audio_resampler","Efficient (16-tap)"));
        select(box64,prefs.getString("box64_build_v2","December 2026"));
        AdapterView.OnItemSelectedListener changed=new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){saveOptions();refresh();}
            public void onNothingSelected(AdapterView<?> parent){}
        };
        for(Spinner s:new Spinner[]{resolution,renderer,turnip,dxvk,fps,presentation,cpu,perfOverlay,dxvkHud,gpuMode,resampler,box64})s.setOnItemSelectedListener(changed);
        for(CheckBox c:new CheckBox[]{audio,secondScreen,passthrough,performanceHints,panelStats,panelAnimation})c.setOnCheckedChangeListener((b,on)->{saveOptions();refresh();});

        setContentView(root);
        controller=new ControllerManager(this,paths.controllerProfile(),event->{});
        refreshPrograms();
        showTab(saved==null?0:saved.getInt("tab",0),true);
    }

    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("tab",tab);}
    @Override protected void onResume(){
        super.onResume();refreshPrograms();handler.post(tick);
        // the panel's STATS key may have changed this while the game ran
        if(panelStats!=null)panelStats.setChecked(prefs.getBoolean("panel_stats",true));
    }
    @Override protected void onPause(){handler.removeCallbacks(tick);saveOptions();super.onPause();}
    @Override protected void onDestroy(){if(controller!=null)controller.close();worker.shutdown();super.onDestroy();}

    private void showTab(int index,boolean focus){
        tab=index;
        for(int i=0;i<pages.size();i++){
            pages.get(i).setVisibility(i==index?View.VISIBLE:View.GONE);
            Button b=tabButtons.get(i);boolean on=i==index;
            b.setTextColor(on?0xff04121c:TEXT);b.setTypeface(on?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
            b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),shape(on?ACCENT:BUTTON,10),null));
        }
        if(focus){
            View first=index==0&&playButton!=null?playButton:pages.get(index).findFocus();
            if(first==null)first=firstFocusable(pages.get(index));
            if(first!=null)first.requestFocus();else tabButtons.get(index).requestFocus();
            pages.get(index).scrollTo(0,0);
        }
    }
    private static View firstFocusable(View view){
        if(view.isFocusable()&&view.getVisibility()==View.VISIBLE&&!(view instanceof ScrollView)&&!(view instanceof LinearLayout))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=firstFocusable(group.getChildAt(i));if(found!=null)return found;}}
        return null;
    }

    private void progress(String text){operationStatus=text;}

    interface Op {void run()throws Exception;}
    private void operation(String label,Op op) {
        if(operationRunning){Toast.makeText(this,"Wait for: "+operationStatus,Toast.LENGTH_SHORT).show();return;}
        operationRunning=true;cancelRequested=false;operationStatus=label+"…";
        SessionService.Busy.begin();
        try{SessionService.ensure(this);}catch(RuntimeException e){Logs.failure(paths.logs,"session_service",e);}
        worker.execute(()->{
            try{op.run();if(operationStatus.endsWith("…"))operationStatus=label+" finished";}
            catch(Exception e){operationStatus=label+" failed: "+e.getMessage();Logs.failure(paths.logs,label,e);}
            finally{SessionService.Busy.end();operationRunning=false;handler.post(()->{refreshPrograms();refresh();});}
        });
    }

    private void sync() {
        String tree=importRecord().optString("tree","");
        if(tree.isEmpty()){Toast.makeText(this,"Import the X3 folder first",Toast.LENGTH_SHORT).show();return;}
        Uri uri=Uri.parse(tree);
        boolean skip=skipArchives.isChecked();
        operation("Sync",()->{JSONObject r=GameImporter.run(this,uri,paths,true,skip,importProgress());operationStatus="Sync finished: "+r.optLong("copied")+" files updated, "+r.optLong("skipped")+" unchanged";});
    }

    private GameImporter.Progress importProgress(){return new GameImporter.Progress(){
        public void update(String text){operationStatus=text;}
        public boolean cancelled(){return cancelRequested;}
    };}

    private void playOrResume(){
        if(runtime.alive()){startActivity(new Intent(this,GameActivity.class));return;}
        if(!RuntimeInstaller.installed(paths)||!paths.game.isDirectory()){Toast.makeText(this,"Install the runtime and import the game first",Toast.LENGTH_LONG).show();showTab(2,true);return;}
        launch();
    }

    static String hudValue(String mode){return mode==null?"off":mode.toLowerCase(Locale.ROOT);}
    static String resamplerValue(String label){return label.startsWith("Wine")?"fir":"sinc";}
    static String gpuModeValue(String label){return label.startsWith("System")?"sysmem":label.startsWith("Tile")?"gmem":"auto";}

    private void launch() {
        saveOptions();
        JSONObject options=new JSONObject();
        try {
            options.put("program",String.valueOf(program.getSelectedItem())).put("arguments",arguments.getText().toString())
                .put("resolution",String.valueOf(resolution.getSelectedItem()))
                .put("renderer",renderer.getSelectedItemPosition()==0?"turnip":"software")
                .put("turnip_driver",String.valueOf(turnip.getSelectedItem())).put("dxvk_version",String.valueOf(dxvk.getSelectedItem()))
                .put("display_fps",Integer.parseInt(String.valueOf(fps.getSelectedItem())))
                .put("presentation_mode",String.valueOf(presentation.getSelectedItem()).equals("RFB")?"rfb":"native_surface")
                .put("cpu_profile",String.valueOf(cpu.getSelectedItem())).put("audio",audio.isChecked())
                .put("dxvk_hud",hudValue(String.valueOf(dxvkHud.getSelectedItem())))
                .put("turnip_rendering",gpuModeValue(String.valueOf(gpuMode.getSelectedItem())))
                .put("audio_resampler",resamplerValue(String.valueOf(resampler.getSelectedItem())))
                .put("box64_build",String.valueOf(box64.getSelectedItem()).startsWith("December")?"next":"pinned")
                .put("diagnostic_logging",diagnostics.isChecked()).put("sound_diagnostics",soundDiagnostics.isChecked())
                .put("profile_main_thread",profileGame.isChecked())
                .put("controller_passthrough",passthrough.isChecked());
        }catch(org.json.JSONException e){return;}
        // Diagnostics are for one run: left on, they slow every later game down (one run with media
        // traces wrote 4.4 GB of log).
        diagnostics.setChecked(false);soundDiagnostics.setChecked(false);saveOptions();
        operation("Launching",()->{runtime.start(options);operationStatus="Game running";handler.post(()->startActivity(new Intent(this,GameActivity.class)));});
    }

    private void saveOptions() {
        if(program==null)return;
        prefs.edit().putString("program",String.valueOf(program.getSelectedItem())).putString("arguments",arguments.getText().toString())
            .putString("resolution",String.valueOf(resolution.getSelectedItem())).putString("renderer_label",String.valueOf(renderer.getSelectedItem()))
            .putString("turnip_driver",String.valueOf(turnip.getSelectedItem())).putString("dxvk_version_v2",String.valueOf(dxvk.getSelectedItem()))
            .putString("display_fps",String.valueOf(fps.getSelectedItem()))
            .putString("presentation",String.valueOf(presentation.getSelectedItem()))
            .putString("cpu_profile_v3",String.valueOf(cpu.getSelectedItem())).putBoolean("audio",audio.isChecked())
            .putString("perf_overlay",String.valueOf(perfOverlay.getSelectedItem())).putString("dxvk_hud_mode",String.valueOf(dxvkHud.getSelectedItem()))
            .putString("gpu_mode",String.valueOf(gpuMode.getSelectedItem())).putBoolean("second_screen",secondScreen.isChecked())
            .putBoolean("diagnostic_logging",diagnostics.isChecked()).putBoolean("sound_diagnostics",soundDiagnostics.isChecked())
            .putBoolean("profile_main_thread",profileGame.isChecked())
            .putBoolean("controller_passthrough",passthrough.isChecked()).putBoolean("performance_hints",performanceHints.isChecked())
            .putBoolean("panel_stats",panelStats.isChecked()).putBoolean("panel_animation",panelAnimation.isChecked())
            .putString("audio_resampler",String.valueOf(resampler.getSelectedItem()))
            .putString("box64_build_v2",String.valueOf(box64.getSelectedItem())).apply();
    }

    private JSONObject importRecord() {
        File file=paths.importRecord();
        if(!file.isFile()||file.length()>65536)return new JSONObject();
        try{return new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));}catch(Exception e){return new JSONObject();}
    }

    private void refreshPrograms() {
        if(program==null)return;
        List<String> found=runtime.programs();
        if(found.isEmpty())found=Collections.singletonList("X3AP.exe");
        String wanted=prefs.getString("program","X3AP.exe");
        program.setAdapter(adapter(found));select(program,wanted);
    }

    private void refresh() {
        boolean installed=RuntimeInstaller.installed(paths);
        String media=MediaAddon.installedVersion(paths);boolean mediaCurrent=MediaAddon.current(paths,mediaManifest);
        runtimeView.setText((installed?"Installed: Debian arm64 · Box64 0.4.4 · Wine 10.0 WoW64 (TRASC client runtime v1)":"Not installed. Download it once (about 338 MB, needs ~1.5 GB free while unpacking).")
            +(!installed?"":mediaCurrent?"\nMedia add-on: installed ("+media+") · music, voices and movies enabled"
                :media!=null?"\nMedia add-on: "+media+" installed; this build expects "+mediaManifest.optString("version")+" (download to update)"
                :"\nMedia add-on: not installed · only sound effects play (music, voices and movies need it)"));
        if(mediaButton!=null){mediaButton.setEnabled(installed&&mediaManifest!=null&&!mediaCurrent&&!operationRunning);
            if(mediaCurrent)mediaButton.setText("Media add-on installed ✓");}
        JSONObject record=importRecord();
        boolean imported=paths.game.isDirectory()&&record.length()>0;
        if(imported){
            StringBuilder text=new StringBuilder(String.format(Locale.ROOT,"Imported: %d files · %.1f GB · %s",record.optInt("files"),record.optLong("bytes")/1e9,record.optString("imported_utc")));
            if(!record.optBoolean("addon_folder"))text.append("\n⚠ No addon/ folder: Albion Prelude data may be missing.");
            JSONObject exe=record.optJSONObject("x3ap");
            if(exe!=null&&exe.has("machine")){
                text.append("\nX3AP.exe: ").append("i386".equals(exe.optString("machine"))?"32-bit":exe.optString("machine"))
                    .append(exe.optBoolean("steam_api")?" · ⚠ Steam build (imports steam_api.dll): it needs the Steam client, which is not in the app. Use the NoSteam X3AP.exe."
                        :" · NoSteam build ✓")
                    .append(exe.optBoolean("large_address_aware")?" · 4 GB aware":" · 2 GB limit (not Large Address Aware)");
            } else if(exe!=null&&exe.has("error"))text.append("\n⚠ X3AP.exe: ").append(exe.optString("error"));
            org.json.JSONArray left=record.optJSONArray("skipped_folders");
            if(left!=null&&left.length()>0){text.append("\nLeft out:");for(int i=0;i<left.length();i++)text.append(i==0?" ":", ").append(left.optString(i));}
            gameView.setText(text);
        } else gameView.setText("Not imported. Pick the folder on your device that contains X3AP.exe (the \"X3 Terran Conflict\" folder with addon/ inside). It is copied into app storage for speed.");

        boolean alive=runtime.alive();
        readinessView.setText((installed?"✓ Runtime installed":"✗ Runtime not installed")
            +(mediaCurrent?"   ✓ Media add-on":"   · Media add-on missing (music, voices, comms faces)")
            +(imported?"   ✓ Game imported":"   ✗ Game not imported")
            +(alive?"\nX3 is running: Play returns to it.":installed&&imported?"\nReady to fly.":"\nFinish Setup first."));
        playButton.setText(alive?"▶  Resume game":"▶  Play X3");playButton.setEnabled(!operationRunning||alive);
        stopButton.setVisibility(alive?View.VISIBLE:View.GONE);
        setupShortcut.setVisibility(installed&&imported?View.GONE:View.VISIBLE);
        summaryView.setText(String.valueOf(resolution.getSelectedItem())+" · "+(renderer.getSelectedItemPosition()==0
                ?"Turnip "+turnip.getSelectedItem()+" · DXVK "+dxvk.getSelectedItem()+(gpuMode.getSelectedItemPosition()==0?"":" · GPU "+gpuModeValue(String.valueOf(gpuMode.getSelectedItem())))
                :"WineD3D")
            +" · "+presentation.getSelectedItem()+" · CPU "+cpu.getSelectedItem()+" · overlay "+perfOverlay.getSelectedItem()
            +(secondScreen.isChecked()?" · second screen panel":"")+(audio.isChecked()?"":" · sound off"));
        String game=alive?"Game running":runtime.status;
        JSONObject launch=runtime.launchState();
        if(launch!=null&&alive)game="Game: "+launch.optString("phase").replace('_',' ')+(launch.has("error")?" · "+launch.optString("error"):"");
        statusView.setText((operationRunning?operationStatus:operationStatus.isEmpty()?"Ready":operationStatus)+" · "+game);
        cancel.setVisibility(operationRunning?View.VISIBLE:View.GONE);
    }

    private void pick(Intent intent,int code){try{startActivityForResult(intent,code);}catch(ActivityNotFoundException e){Toast.makeText(this,"No file picker available",Toast.LENGTH_LONG).show();}}

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==PICK_GAME){
            try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}
            if(runtime.alive()){Toast.makeText(this,"Stop the game before importing",Toast.LENGTH_LONG).show();return;}
            boolean skip=skipArchives.isChecked();
            operation("Import",()->{JSONObject r=GameImporter.run(this,uri,paths,false,skip,importProgress());operationStatus=String.format(Locale.ROOT,"Imported %d files (%.1f GB)",r.optInt("files"),r.optLong("bytes")/1e9);});
        } else if(request==PICK_RUNTIME){
            operation("Runtime install",()->{try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot read the selected file");RuntimeInstaller.installOffline(paths,in,this::progress);}});
        } else if(request==EXPORT_LOGS){
            operation("Log export",()->{
                JSONObject meta=new JSONObject().put("version",BuildConfig.VERSION_NAME).put("created_utc",java.time.Instant.now().toString())
                    .put("device",Build.MANUFACTURER+" "+Build.MODEL).put("android_sdk",Build.VERSION.SDK_INT).put("runtime_installed",RuntimeInstaller.installed(paths))
                    .put("import",importRecord()).put("game_running",runtime.alive()).put("status",runtime.status)
                    .put("device_settings",DeviceSettings.snapshot(this)).put("displays",SecondScreen.describeDisplays(this));
                File last=new File(paths.work,"last-launch.json");
                if(last.isFile()&&last.length()<65536)meta.put("last_launch",new JSONObject(new String(Files.readAllBytes(last.toPath()),StandardCharsets.UTF_8)));
                try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException("Cannot write the selected file");Logs.export(paths.logs,meta,out);}
                operationStatus="Logs exported";
            });
        }
    }

    /** Gamepad: A selects the focused control, B goes back to Play, L1/R1 switch pages, Start plays. */
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int code=event.getKeyCode();boolean press=event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0;
        if(code==KeyEvent.KEYCODE_BUTTON_A){
            dispatchKeyEvent(new KeyEvent(event.getDownTime(),event.getEventTime(),event.getAction(),KeyEvent.KEYCODE_DPAD_CENTER,event.getRepeatCount()));return true;
        }
        if(code==KeyEvent.KEYCODE_BUTTON_B){if(event.getAction()==KeyEvent.ACTION_UP){if(tab!=0)showTab(0,true);else onBackPressed();}return true;}
        if(code==KeyEvent.KEYCODE_BUTTON_L1||code==KeyEvent.KEYCODE_BUTTON_R1){if(press)showTab((tab+(code==KeyEvent.KEYCODE_BUTTON_L1?2:1))%3,true);return true;}
        if(code==KeyEvent.KEYCODE_BUTTON_START){if(press)playOrResume();return true;}
        return super.dispatchKeyEvent(event);
    }

    // --- small view helpers ---
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    /** A ring drawn over any control while it has focus, so gamepad users can see where they are. */
    private <T extends View> T focusRing(T view){
        view.setFocusable(true);
        GradientDrawable ring=new GradientDrawable();ring.setColor(0);ring.setStroke(dp(3),ACCENT);ring.setCornerRadius(dp(10));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},ring);states.addState(new int[]{},new ColorDrawable(0));
        view.setForeground(states);return view;
    }
    private LinearLayout page(FrameLayout content){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVisibility(View.GONE);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(0,0,0,dp(16));
        scroll.addView(page);content.addView(scroll,new FrameLayout.LayoutParams(-1,-1));pages.add(scroll);return page;
    }
    private LinearLayout card(LinearLayout parent,String heading){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(12),dp(16),dp(14));card.setBackground(shape(CARD,14));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(12);parent.addView(card,params);
        if(heading!=null){TextView h=new TextView(this);h.setText(heading);h.setTextSize(17);h.setTypeface(Typeface.DEFAULT_BOLD);h.setTextColor(TEXT);card.addView(h);}
        return card;
    }
    private LinearLayout row(LinearLayout parent){LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);parent.addView(row);return row;}
    private TextView text(LinearLayout parent,String value,int color,int size){TextView t=new TextView(this);t.setText(value);t.setTextColor(color);t.setTextSize(size);t.setPadding(0,dp(4),0,dp(4));parent.addView(t);return t;}
    private void label(LinearLayout parent,String value){TextView t=text(parent,value,MUTED,13);t.setPadding(0,dp(8),0,0);}
    private LinearLayout.LayoutParams sized(int width,int height){LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(width,height);params.setMargins(0,dp(8),dp(10),0);return params;}
    private Button button(LinearLayout parent,String title,View.OnClickListener action){
        Button b=focusRing(new Button(this));b.setText(title);b.setAllCaps(false);b.setTextColor(Color.WHITE);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffffff),shape(BUTTON,10),null));b.setOnClickListener(action);
        parent.addView(b,sized(-2,dp(48)));return b;
    }
    private ArrayAdapter<String> adapter(List<String> items){return new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new ArrayList<>(items));}
    private Spinner spinner(LinearLayout parent,List<String> items){Spinner s=focusRing(new Spinner(this));s.setAdapter(adapter(items));parent.addView(s);return s;}
    private CheckBox check(LinearLayout parent,String title,boolean checked){CheckBox c=focusRing(new CheckBox(this));c.setText(title);c.setTextColor(TEXT);c.setChecked(checked);parent.addView(c);return c;}
    private static void select(Spinner spinner,String value){
        for(int i=0;i<spinner.getCount();i++)if(String.valueOf(spinner.getItemAtPosition(i)).equals(value)){spinner.setSelection(i);return;}
    }
}
