package dev.aeris.frameprobe;
import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.text.*;
public class Editor extends Activity {
    EditText e;
    volatile boolean focus,ready;
    int version; volatile int height;
    final StringBuilder letters=new StringBuilder();
    public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setDecorFitsSystemWindows(false);
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);l.setPadding(60,240,60,0);
        TextView title=new TextView(this);
        title.setText("Aeris  /  A024\nSynthetic typing test\nPlease keep this screen open.");
        title.setTextSize(22); l.addView(title);
        e=new EditText(this){
            protected void onDraw(android.graphics.Canvas c) {
                super.onDraw(c);Trial.mark("text/"+version);
            }
        };
        e.setInputType(InputType.TYPE_CLASS_TEXT); if(android.provider.Settings.Secure.getString(getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD).startsWith("com.google.android.inputmethod.latin/")) e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);e.setSaveEnabled(false);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setCursorVisible(false);
        l.addView(e);setContentView(l);e.requestFocus();
        e.addTextChangedListener(new TextWatcher(){
            public void onTextChanged(CharSequence s,int start,int before,int after){
                Trial.mark("edit/"+(++version));
                if(after==1 && before==0 && Character.isLetter(s.charAt(start))) letters.append(s.charAt(start));
            }
            public void beforeTextChanged(CharSequence s,int start,int before,int after){}
            public void afterTextChanged(Editable s){}
        });
        l.setOnApplyWindowInsetsListener((v,in)->{
            height=in.getInsets(WindowInsets.Type.ime()).bottom; ready=in.isVisible(WindowInsets.Type.ime()) && height>0;
            return in;
        });
    }
    public void onWindowFocusChanged(boolean f){
        super.onWindowFocusChanged(f);focus=f;
        if(f)e.post(()->e.getWindowInsetsController().show(WindowInsets.Type.ime()));
    }
}
