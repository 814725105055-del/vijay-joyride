package org.buddy.fixture;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
/** Harmless local fixture; no network, financial functions, account or personal information. */
public final class FixtureActivity extends Activity {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(this);
        title.setText("Synthetic fixture");
        box.addView(title);
        EditText field=new EditText(this);
        field.setHint("Synthetic field");
        field.setSingleLine(true);
        box.addView(field);
        setContentView(box);
        field.requestFocus();
    }
}
