package local.yueban.independent;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Read only the name and CRC from RetroArch's installed, flat RARCHDB records. */
final class RetroDatabase {
    private static final int LIMIT=16*1024*1024;
    static Map<Integer,String> fromPackage(String apk,String system) throws IOException {
        try(ZipFile zip=new ZipFile(apk)){
            ZipEntry entry=zip.getEntry("assets/database/rdb/"+system+".rdb");
            if(entry==null || entry.getSize()<=16 || entry.getSize()>LIMIT)return Collections.emptyMap();
            try(InputStream stream=zip.getInputStream(entry)){return read(stream);}
        }
    }
    private static int length(DataInputStream in,int tag)throws IOException{
        if((tag&0xe0)==0xa0)return tag&31;
        switch(tag){
            case 0xc4:case 0xd9:return in.readUnsignedByte();
            case 0xc5:case 0xda:return in.readUnsignedShort();
            case 0xc6:case 0xdb:
                int size=in.readInt();
                if(size>=0&&size<=65536)return size;
                break;
        }
        throw new IOException("Unsupported field");
    }
    private static void skip(DataInputStream in,int tag)throws IOException{
        if(tag<=127||tag>=224||tag==192||tag==194||tag==195)return;
        int n;
        switch(tag){
            case 204:case 208:n=1;break;
            case 205:case 209:n=2;break;
            case 202:case 206:case 210:n=4;break;
            case 203:case 207:case 211:n=8;break;
            default:n=length(in,tag);
        }
        if(in.skipBytes(n)!=n)throw new EOFException();
    }
    static Map<Integer,String> read(InputStream stream)throws IOException{
        DataInputStream in=new DataInputStream(new BufferedInputStream(stream,65536));
        if(in.readLong()!=0x5241524348444200L)throw new IOException("RARCHDB header");
        long end=in.readLong();
        if(end<17 || end>LIMIT)throw new IOException("RARCHDB size");
        Map<Integer,String> names=new HashMap<>();
        byte[] buf=new byte[1024];
        for(int row=0;row<60000;row++){
            if((row&255)==0 && Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int tag=in.readUnsignedByte();
            if(tag==192)return names;
            int fields=(tag&240)==128?tag&15:tag==222?in.readUnsignedShort():-1;
            if(fields<0||fields>96)throw new IOException("RARCHDB record");
            String name=null;
            Integer crc=null;
            for(int j=0;j<fields;j++){
                int len=length(in,in.readUnsignedByte());
                if(len>128)throw new IOException("RARCHDB key");
                in.readFully(buf,0,len);
                int t=in.readUnsignedByte();
                if(len==4&&buf[0]=='n'&&buf[1]=='a'&&buf[2]=='m'&&buf[3]=='e'){
                    int n=length(in,t);
                    if(n>buf.length)throw new IOException("RARCHDB name");
                    in.readFully(buf,0,n);
                    name=new String(buf,0,n,StandardCharsets.UTF_8);
                }else if(len==3&&buf[0]=='c'&&buf[1]=='r'&&buf[2]=='c'&&t==196){
                    if(in.readUnsignedByte()!=4)throw new IOException("RARCHDB CRC");
                    crc=in.readInt();
                }else skip(in,t);
            }
            if(name!=null&&crc!=null){
                String prior=names.put(crc,name);
                if(prior!=null&&!prior.equals(name))names.put(crc,"");
            }
        }
        throw new IOException("RARCHDB limit");
    }
    static String lookup(InputStream stream,String platform,Map<Integer,String> names)throws IOException{
        if(stream==null||names.isEmpty())return "";
        byte[] buffer=new byte[32768];
        int size=0,skip=0;
        CRC32 full=new CRC32(),body=new CRC32();
        while(true){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            int n=stream.read(buffer);
            if(n<0)break;
            if(n==0||size>LIMIT-n)return "";
            full.update(buffer,0,n);
            if(size==0)skip=platform.equals("FC")?16:platform.equals("SFC")?512:0;
            int start=Math.min(n,Math.max(0,skip-size));
            if(skip>0)body.update(buffer,start,n-start);
            size+=n;
        }
        if(size<16)return "";
        String exact=names.get((int)full.getValue());
        if(exact!=null)return exact;
        if(skip==0||size<=skip||size%1024!=skip)return "";
        return names.getOrDefault((int)body.getValue(),"");
    }
}
