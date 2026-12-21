package dev.aeris.frameprobe;
import android.app.*;
import android.os.*;
import android.view.*;
import android.content.*;
import android.provider.Settings;
import android.text.*;
public class Trial extends Instrumentation {
    UiAutomation ui;
    Editor a;
    Bundle out=new Bundle();
    String ime;
    String mode; int height;
    int dx,dy;
    public void onCreate(Bundle b){
        super.onCreate(b);
        ime=b.getString("ime");
        mode=b.getString("mode"); height=Integer.parseInt(b.getString("height","966"));
        start();
    }
    static void mark(String t){Trace.beginSection("AR:"+t);Trace.endSection();}
    void guard(){
        if(!a.ready || (a.height!=height && !mode.equals("probe")) || !a.focus || !ime.equals(Settings.Secure.getString(a.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD)))throw new IllegalStateException("window");
    }
    void send(long d,int action,int id,String contacts){
        guard();
        int n=contacts.length();
        MotionEvent.PointerProperties[] pp=new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] pc=new MotionEvent.PointerCoords[n];
        for(int i=0;i<n;i++){
            pp[i]=new MotionEvent.PointerProperties();pp[i].id= n==2?i:id;pp[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            String keys="qwertyuiopasdfghjklzxcvbnm<, .";
            int k=keys.indexOf(contacts.charAt(i));
            pc[i]=new MotionEvent.PointerCoords();
            pc[i].x=new int[]{67,192,317,442,567,693,818,943,1068,1193,128,254,379,505,630,755,881,1006,1132,255,380,505,630,755,880,1005,1161,339,677,1015}[k]+dx;
            pc[i].y=(k<10?2042:k<19?2211:k<27?2381:2550)+dy;
            pc[i].touchMajor=38; pc[i].touchMinor=28;
            pc[i].pressure=1; pc[i].size=.08f;
        }
        long now=SystemClock.uptimeMillis();
        MotionEvent ev=MotionEvent.obtain(d,now,action,n,pp,pc,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        mark((action==2?"move":action==3?"abort":(action&255)==0 || (action&255)==5?"sendD":"sendU")+id);
        boolean ok=ui.injectInputEvent(ev,false);ev.recycle();
        if(!ok)throw new IllegalStateException("inject");
    }
    void until(long t){long w=t-SystemClock.uptimeMillis();if(w>0)SystemClock.sleep(w);}
    void tap(String c,int x,int y,int hold,int drift){
        long d=SystemClock.uptimeMillis();
        dx=x;dy=y;send(d,0,0,c);
        if(drift!=0){
            until(d+hold/2); dx+=drift; dy-=9; send(d,2,0,c);
        }
        until(d+hold);send(d,1,0,c);
    }
    void pair(String p,boolean reverse){
        int first=reverse?1:0;
        long d=SystemClock.uptimeMillis();
        dx=-17;dy=14;
        send(d,0,0,p.substring(0,1));
        until(d+36);send(d,261,1,p);
        dx=-8;dy=9;until(d+53);send(d,2,0,p);
        until(d+74);send(d,6|(first<<8),first,p);
        until(d+115);send(d,1,1-first,p.substring(1-first,2-first));
        until(d+137);
    }
    void burst(String s){
        long base=SystemClock.uptimeMillis();
        for(int i=0;i<s.length();i++){
            until(base);
            tap(s.substring(i,i+1),new int[]{-41,32,-15,55,-56,22}[i%6],
                new int[]{36,-42,20,-23,48,-51,19}[i%7],
                new int[]{37,54,28,49,64,42,33}[i%7],i%2==0?12:-13);
            base+=new int[]{77,91,62,70,88,80,61}[i%7];
        }
    }
    void runCase(){
        String expected="",raw="";
        switch(mode){
            case "probe":break;
            case "short":
                expected="go to my home in a quiet place now ";
                raw=expected.replace(" ","");
                long base=SystemClock.uptimeMillis();
                for(int i=0;i<expected.length();i++){
                    until(base+i*82);
                    tap(expected.substring(i,i+1),new int[]{-38,31,-15,46,-45,21}[i%6],
                        new int[]{24,-33,21,-23,35,-30,14}[i%7],
                        new int[]{16,20,24,28,32,38,48}[i%7],0);
                }
                break;
            case "roll":
                String segment="go to my home in a quiet place now a";
                expected=segment+" "+segment+" ";
                raw=expected.replace(" ","");
                for(int i=0;i<expected.length();i+=2)pair(expected.substring(i,i+2),i%4==2);
                break;
            case "burst":
                expected="go to my home in a quiet place now ";
                raw=expected.replace(" ",""); burst(expected);break;
            case "order":
                pair("ab",false); pair("cd",true); pair("ee",true);
                pair(" f",true); pair("gh",false); pair(" i",true);
                pair("jk",true); pair("l,",true); pair("m.",true);
                expected="abcdee fgh ijkl, m. ";raw="abcdefghijklm".replace("d","de");break;
            case "delete":
                tap("q",12,8,90,13);SystemClock.sleep(70);
                pair("p<",true); pair("la",true);pair("<z",true);
                expected="qlz";raw="qplaz";break;
            case "edge":
                String keys="qpalqpalqpalqpal";
                for(int i=0;i<keys.length();i++){
                    int x=new int[]{-59,59,-59,59,60,-60,60,-60,-47,47,-49,49,43,-43,47,-47}[i];
                    tap(keys.substring(i,i+1),x,i<8?0:i<12?-64:65,i==8?244:i%2==0?58:88,i%2==0?13:-12);
                    SystemClock.sleep(45);
                }
                expected=raw=keys;break;
            case "margin":
                tap("a",-90,0,80,0);SystemClock.sleep(90);tap("l",90,0,80,0);SystemClock.sleep(100);
                tap("q",-65,0,90,0);SystemClock.sleep(70);tap("p",65,0,90,0);break;
            case "error":
                burst("teh ");SystemClock.sleep(490);
                burst("hell"); tap("p",-58,0,83,8);SystemClock.sleep(180);tap(" ",0,0,63,0);
                SystemClock.sleep(480);burst("helo ");SystemClock.sleep(510);burst("hello ");
                expected="the hello hello hello ";raw="tehhellphelohello";break;
            case "shortcut":
                burst("hi ");SystemClock.sleep(160);tap(" ",21,13,56,0);
                expected="hi. ";raw="hi";break;
            default: throw new IllegalStateException("mode");
        }
        mark("sent");SystemClock.sleep(430);
        final String goal=expected, literal=raw;
        runOnMainSync(()->{
            Editable v=a.e.getText();
            boolean equal=TextUtils.equals(goal,v);
            int wordHits=0;
            String[] words=goal.split(" "), got=v.toString().split(" ");
            for(int i=0;i<words.length && i<got.length;i++)if(words[i].equals(got[i]))wordHits++;
            String klass="other";
            if(TextUtils.equals("go t. my hom. in . quiet place now ",v))klass="period";
            if(TextUtils.equals("abcdeef ghi jkl, m. ",v))klass="spaceSwap";
            if(TextUtils.equals("pla",v))klass="deleteSwap";
            if(TextUtils.equals("the hellp helo hello ",v))klass="knownOnly";
            if(equal)klass="ok";
            out.putString("case0","exact="+equal+" raw="+literal.contentEquals(a.letters)+" rawN="+a.letters.length()+" wordHits="+wordHits+" delta="+(v.length()-goal.length())+" edits="+a.version+" class="+klass);
            mark(equal?"match":"mismatch");
        });
    }
    public void onStart(){
        try{
            if(!ime.equals("com.aeris.frameb/com.aeris.ime.service.AerisInputMethodService") && !ime.equals("com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"))throw new IllegalStateException("ime");
            ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            a=(Editor)startActivitySync(new Intent(getTargetContext(),Editor.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            for(int i=0;i<60 && (!a.ready||!a.focus);i++)SystemClock.sleep(100);
            SystemClock.sleep(700);
            out.putFloat("displayHz",a.getDisplay().getRefreshRate());
            if(a.getWindowManager().getCurrentWindowMetrics().getBounds().width()!=1260 || a.getWindowManager().getCurrentWindowMetrics().getBounds().height()!=2800)throw new IllegalStateException("size");
            out.putInt("height",a.height);guard();mark("start");
            runCase();
            mark("end");out.putFloat("finishHz",a.getDisplay().getRefreshRate());
        }catch(Throwable t){out.putString("problem",t.getClass().getName()+" "+(t instanceof IllegalStateException?t.getMessage():""));}
        if(a!=null){runOnMainSync(()->a.finishAndRemoveTask());SystemClock.sleep(300);}
        finish(0,out);
    }
}
