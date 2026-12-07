package com.yutamusic.app;
import android.content.Context;import android.database.Cursor;import android.provider.MediaStore;import java.util.ArrayList;import java.util.List;
public final class OfflineLibrary {
 public static final class Song{public final String uri,title,artist;public Song(String u,String t,String a){uri=u;title=t;artist=a;}}
 public static List<Song> scan(Context c){List<Song> out=new ArrayList<>();String[] projection={MediaStore.Audio.Media._ID,MediaStore.Audio.Media.TITLE,MediaStore.Audio.Media.ARTIST};String selection=MediaStore.Audio.Media.IS_MUSIC+"!=0";try(Cursor cur=c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,projection,selection,null,MediaStore.Audio.Media.TITLE+" COLLATE NOCASE ASC")){if(cur!=null){int id=cur.getColumnIndexOrThrow(MediaStore.Audio.Media._ID),title=cur.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE),artist=cur.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);while(cur.moveToNext()){String uri=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI+"/"+cur.getLong(id);out.add(new Song(uri,cur.getString(title),cur.getString(artist)));}}}catch(Exception ignored){}return out;}
}
