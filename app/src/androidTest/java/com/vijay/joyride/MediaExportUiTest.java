package com.vijay.joyride;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import java.io.ByteArrayInputStream;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Android UI/integration smoke test for CodeExport and Video Trim/Mute controls.
 * NOTE: Compiled against android-35 SDK only. Android runtime execution is
 * NOT TESTED in environments without a connected device or KVM emulator.
 */
public final class MediaExportUiTest extends Instrumentation {
    private int passed;

    private void check(String name, boolean ok) {
        if (!ok) throw new AssertionError(name);
        passed++;
        Bundle b = new Bundle();
        b.putString("stream", "PASS " + name + "\n");
        sendStatus(0, b);
    }

    private Button findButton(View root, String text) {
        if (root instanceof Button) {
            CharSequence label = ((Button) root).getText();
            if (label != null && label.toString().equals(text)) return (Button) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                Button found = findButton(g.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            // 1. Verify CodeExport unknown display name contract inside Android runtime.
            CodeExport.Plan plan = CodeExport.prepare("ohm.py", CodeExport.sampleOhmLawPython());
            CodeExport.Verification unk = CodeExport.verifyStream(
                plan, new ByteArrayInputStream(plan.copyBytes()), null);
            check("CodeExport reports unknown when provider name missing",
                unk.ok() && !unk.displayNameKnown() && "unknown".equals(unk.displayName()));

            // 2. Verify MediaExportHelper cancel contract inside Android runtime.
            AtomicBoolean cancelled = new AtomicBoolean(true);
            MediaExportHelper.CopyResult cr = MediaExportHelper.copyWithCancel(
                new ByteArrayInputStream(new byte[]{1, 2, 3}),
                new java.io.ByteArrayOutputStream(), 3, cancelled, 0L);
            check("MediaExportHelper aborts immediately when cancelled", !cr.ok);

            // 3. Launch MainActivity and verify user-facing Export Code & Trim/Mute Video buttons exist.
            Activity act = startActivitySync(
                new android.content.Intent(getTargetContext(), MainActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            runOnMainSync(() -> {
                View decor = act.getWindow().getDecorView();
                Button codeBtn = findButton(decor, "Export code file (review & verify)");
                Button shareBtn = findButton(decor, "Share file (verified • SAF)");
                Button videoBtn = findButton(decor, "Trim & mute video (MP4 • beta)");
                Button cancelBtn = findButton(decor, "Cancel video export");
                Button notesBtn = findButton(decor, "Local notes (opt-in)");
                Button reminderBtn = findButton(decor, "Local reminder (opt-in)");
                Button aiFixtureBtn = findButton(decor, "Test AI tool flow (synthetic • not live AI)");
                Button cancelAiBtn = findButton(decor, "Cancel AI request");
                Button codeModeBtn = findButton(decor, "Code work (multi-language • review & SAF export)");
                check("MainActivity exposes Export code file button", codeBtn != null && codeBtn.isEnabled());
                check("MainActivity exposes Share file SAF button", shareBtn != null && shareBtn.isEnabled());
                check("MainActivity exposes Trim & mute video button", videoBtn != null && videoBtn.isEnabled());
                check("MainActivity exposes Local notes button", notesBtn != null && notesBtn.isEnabled());
                check("MainActivity exposes Local reminder button", reminderBtn != null && reminderBtn.isEnabled());
                check("MainActivity exposes synthetic AI tool fixture button", aiFixtureBtn != null && aiFixtureBtn.isEnabled());
                check("MainActivity exposes Code work mode radio button", codeModeBtn != null && codeModeBtn.isEnabled());
                check("Cancel video export hidden when idle", cancelBtn != null && cancelBtn.getVisibility() != View.VISIBLE);
                check("Cancel AI request hidden when idle", cancelAiBtn != null && cancelAiBtn.getVisibility() != View.VISIBLE);
            });
            act.finish();

            result.putString("stream", "MEDIA/EXPORT UI TESTS PASSED: " + passed + "\n");
            finish(-1, result);
        } catch (Throwable t) {
            result.putString("stream", "MEDIA/EXPORT UI TEST FAILED: " + t + "\n");
            finish(0, result);
        }
    }
}
