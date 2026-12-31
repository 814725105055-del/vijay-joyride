package org.buddy.fixture;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** TEST APK only. Real DocumentsUI URI grants; no production provider, external account, or user files. */
public final class SyntheticDocuments extends DocumentsProvider {
    private static final String ROOT="root", ROOT_TITLE="Buddy SAF Fixture";
    private static final String SOURCE="b25_source.mp4", DENIED="b25_denied.mp4", CORRUPT="b25_corrupt.mp4";
    private static final Set<String> OUTPUTS=Set.of("b25_saved_crop.mp4","b25_cancelled.mp4","b25_bad_output.mp4","b25_sample.py");
    private static final String[] ROOT_COLS={Root.COLUMN_ROOT_ID,Root.COLUMN_DOCUMENT_ID,Root.COLUMN_TITLE,Root.COLUMN_FLAGS,Root.COLUMN_MIME_TYPES,Root.COLUMN_ICON};
    private static final String[] DOC_COLS={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE};
    private File directory;
    @Override public boolean onCreate(){
        directory=new File(getContext().getFilesDir(),"safdocs");
        if(!directory.exists()&&!directory.mkdirs())return false;
        try{
            File src=new File(directory,SOURCE);
            if(!src.exists())try(InputStream in=getContext().getAssets().open(SOURCE);OutputStream out=new FileOutputStream(src)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
            File bad=new File(directory,CORRUPT);
            if(!bad.exists())try(OutputStream out=new FileOutputStream(bad)){out.write("synthetic invalid MP4".getBytes(StandardCharsets.US_ASCII));}
            return true;
        }catch(IOException e){return false;}
    }
    private synchronized void event(String line){
        try(OutputStream out=new FileOutputStream(new File(getContext().getFilesDir(),"saf-events.txt"),true)){
            out.write((line+"\n").getBytes(StandardCharsets.UTF_8));
        }catch(IOException e){throw new IllegalStateException("fixture event log unavailable",e);}
    }
    private static void value(MatrixCursor.RowBuilder row,String[] cols,String key,Object val){if(Arrays.asList(cols).contains(key))row.add(key,val);}
    @Override public Cursor queryRoots(String[] projection){
        String[] cols=projection==null?ROOT_COLS:projection;
        MatrixCursor cur=new MatrixCursor(cols);MatrixCursor.RowBuilder row=cur.newRow();
        value(row,cols,Root.COLUMN_ROOT_ID,ROOT);value(row,cols,Root.COLUMN_DOCUMENT_ID,ROOT);value(row,cols,Root.COLUMN_TITLE,ROOT_TITLE);
        value(row,cols,Root.COLUMN_FLAGS,Root.FLAG_SUPPORTS_CREATE|Root.FLAG_LOCAL_ONLY);
        value(row,cols,Root.COLUMN_MIME_TYPES,"video/mp4\ntext/*");value(row,cols,Root.COLUMN_ICON,android.R.drawable.ic_menu_save);
        return cur;
    }
    private boolean known(String id){return SOURCE.equals(id)||DENIED.equals(id)||CORRUPT.equals(id)||OUTPUTS.contains(id);}
    private File existing(String id)throws FileNotFoundException{
        if(!known(id))throw new FileNotFoundException("Unknown synthetic fixture");
        File f=new File(directory,DENIED.equals(id)?SOURCE:id);
        if(!f.isFile())throw new FileNotFoundException("Synthetic fixture absent");
        return f;
    }
    private String mime(String id){return id.endsWith(".py")?"text/x-python":"video/mp4";}
    private void row(MatrixCursor cur,String[] cols,String id)throws FileNotFoundException{
        MatrixCursor.RowBuilder r=cur.newRow();value(r,cols,Document.COLUMN_DOCUMENT_ID,id);
        value(r,cols,Document.COLUMN_DISPLAY_NAME,ROOT.equals(id)?"Buddy SAF Folder":id);
        if(ROOT.equals(id)){value(r,cols,Document.COLUMN_MIME_TYPE,Document.MIME_TYPE_DIR);value(r,cols,Document.COLUMN_FLAGS,Document.FLAG_DIR_SUPPORTS_CREATE);return;}
        File f=existing(id);
        value(r,cols,Document.COLUMN_MIME_TYPE,mime(id));
        value(r,cols,Document.COLUMN_FLAGS,OUTPUTS.contains(id)?Document.FLAG_SUPPORTS_WRITE|Document.FLAG_SUPPORTS_DELETE:0);
        value(r,cols,Document.COLUMN_SIZE,f.length());
    }
    @Override public Cursor queryDocument(String id,String[] projection)throws FileNotFoundException{
        String[] cols=projection==null?DOC_COLS:projection;MatrixCursor c=new MatrixCursor(cols);row(c,cols,id);return c;
    }
    @Override public Cursor queryChildDocuments(String id,String[] projection,String sort)throws FileNotFoundException{
        if(!ROOT.equals(id))throw new FileNotFoundException("Unknown root");
        String[] cols=projection==null?DOC_COLS:projection;MatrixCursor c=new MatrixCursor(cols);
        for(String input:new String[]{SOURCE,DENIED,CORRUPT})row(c,cols,input);
        for(String name:OUTPUTS)if(new File(directory,name).isFile())row(c,cols,name);
        return c;
    }
    @Override public boolean isChildDocument(String parent,String doc){return ROOT.equals(parent)&&known(doc);}
    @Override public String getDocumentType(String id)throws FileNotFoundException{
        if(ROOT.equals(id))return Document.MIME_TYPE_DIR;
        existing(id);return mime(id);
    }
    @Override public String createDocument(String parent,String type,String name)throws FileNotFoundException{
        if(!ROOT.equals(parent)||!OUTPUTS.contains(name)||!mime(name).equals(type))throw new FileNotFoundException("Only named synthetic output allowed; MIME must match");
        try{
            if(!new File(directory,name).createNewFile())throw new FileNotFoundException("Synthetic destination already exists");
            event("CREATE "+name+" "+type);return name;
        }catch(IOException e){throw new FileNotFoundException("Synthetic destination creation refused");}
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        File f=existing(id);if(DENIED.equals(id)){event("DENIED "+id);throw new FileNotFoundException("Synthetic read denied");}
        boolean write=mode.contains("w")||mode.contains("+");
        if(write&&!OUTPUTS.contains(id)){event("DENIED WRITE "+id);throw new FileNotFoundException("Synthetic input read only");}
        if("b25_bad_output.mp4".equals(id)&&!write&&f.length()>0){event("CORRUPT READBACK "+id);f=existing(CORRUPT);}
        event((write?"WRITE ":"READ ")+id);
        return ParcelFileDescriptor.open(f,ParcelFileDescriptor.parseMode(mode));
    }
    @Override public void deleteDocument(String id)throws FileNotFoundException{
        if(!OUTPUTS.contains(id)||!existing(id).delete())throw new FileNotFoundException("Synthetic deletion refused");
        event("DELETE "+id);
    }
}
