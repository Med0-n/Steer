package ch.scootnav.bridge;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
final class NaviPacket {
 static byte[] number(long value){return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt((int)Math.max(0,Math.min(0xffffffffL,value))).array();}
 static byte[] info(MapsState.Sample s){return ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN).putInt(s.remaining).putInt(s.seconds).putShort((short)s.icon).putInt(s.step).putShort((short)0).putShort((short)1).array();}
 static byte[] road(String text){String safe=tftSafe(text);byte[] b=safe.getBytes(StandardCharsets.UTF_8);int n=Math.min(39,b.length);while(n<b.length&&n>0&&(b[n]&0xc0)==0x80)n--;byte[] out=Arrays.copyOf(b,n+1);out[n]=0;return out;}

 static String tftSafe(String text){
  if(text==null) return "";
  // First pass: explicit replacements for common precomposed chars.
  String pre = text
   .replace('À','A').replace('Á','A').replace('Â','A').replace('Ã','A').replace('Ä','A').replace('Å','A')
   .replace('à','a').replace('á','a').replace('â','a').replace('ã','a').replace('ä','a').replace('å','a')
   .replace('Ç','C').replace('ç','c')
   .replace('È','E').replace('É','E').replace('Ê','E').replace('Ë','E')
   .replace('è','e').replace('é','e').replace('ê','e').replace('ë','e')
   .replace('Ì','I').replace('Í','I').replace('Î','I').replace('Ï','I')
   .replace('ì','i').replace('í','i').replace('î','i').replace('ï','i')
   .replace('Ñ','N').replace('ñ','n')
   .replace('Ò','O').replace('Ó','O').replace('Ô','O').replace('Õ','O').replace('Ö','O').replace('Ø','O')
   .replace('ò','o').replace('ó','o').replace('ô','o').replace('õ','o').replace('ö','o').replace('ø','o')
   .replace('Ù','U').replace('Ú','U').replace('Û','U').replace('Ü','U')
   .replace('ù','u').replace('ú','u').replace('û','u').replace('ü','u')
   .replace('Ý','Y').replace('ý','y').replace('ÿ','y').replace('Ÿ','Y')
   .replace('ß','s').replace('æ','a').replace('Æ','A').replace('œ','o').replace('Œ','O')
   .replace('ð','d').replace('Ð','D').replace('þ','t').replace('Þ','T')
   .replace('ł','l').replace('Ł','L');
  StringBuilder out=new StringBuilder(pre.length());
  java.text.Normalizer.normalize(pre, java.text.Normalizer.Form.NFD).codePoints().forEach(cp -> {
   if(cp>=0x0300 && cp<=0x036F) return; // strip all combining accents/marks
   if(cp=='\n' || cp=='\r' || cp=='\t') { out.append(' '); return; }
   if(cp < 32 || cp == 127) return;
   if(cp <= 0x7E) { out.appendCodePoint(cp); return; } // ASCII safe
   if(cp=='\u2019' || cp=='\u2018') { out.append('\''); return; }
   if(cp=='\u201C' || cp=='\u201D') { out.append('"'); return; }
   if(cp=='\u2013' || cp=='\u2014' || cp=='\u2212') { out.append('-'); return; }
   // Any remaining non-ASCII: try to fold to base ASCII letter/digit, else space.
   char folded = foldAscii(cp);
   if(folded != 0) out.append(folded); else out.append(' ');
  });
  return out.toString().replaceAll("\\s+", " ").trim();
 }

 private static char foldAscii(int cp){
  // Last-resort fold for Latin letters that survived NFD.
  if(cp >= 'A' && cp <= 'Z') return (char) cp;
  if(cp >= 'a' && cp <= 'z') return (char) cp;
  if(cp >= '0' && cp <= '9') return (char) cp;
  // Basic Latin supplement / Latin Extended blocks: map by NFD base where possible
  String n = java.text.Normalizer.normalize(new String(Character.toChars(cp)), java.text.Normalizer.Form.NFD);
  for(int i=0;i<n.length();i++){
   char c=n.charAt(i);
   if(c>=0x20 && c<=0x7E) return c;
  }
  return 0;
 }
}
