package dev.aeris.frameprobe;
import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.text.*;
public class Editor extends Activity {
    EditText e;
    volatile boolean focus,ready;
    int version;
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
        e.setInputType(InputType.TYPE_CLASS_TEXT);e.setSaveEnabled(false);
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
            ready=in.isVisible(WindowInsets.Type.ime()) && in.getInsets(WindowInsets.Type.ime()).bottom==966;
            return in;
        });
    }
    public void onWindowFocusChanged(boolean f){
        super.onWindowFocusChanged(f);focus=f;
        if(f)e.post(()->e.getWindowInsetsController().show(WindowInsets.Type.ime()));
    }
}
