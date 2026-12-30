package vn.toiuuxiaomi;
import java.io.*; import java.util.*; import java.util.regex.*; import javax.xml.parsers.*; import org.w3c.dom.*;
public class MergeCheck {
  static Map<String,String> vals(byte[] b, boolean text) throws Exception {
    Map<String,String> o=new HashMap<>(); NodeList l=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(b)).getDocumentElement().getChildNodes();
    for(int i=0;i<l.getLength();i++) if(l.item(i) instanceof Element){ Element e=(Element)l.item(i); boolean s=e.getTagName().matches("string|string-array|plurals"); if(s==text) o.put(e.getTagName()+"/"+e.getAttribute("name"),e.getTextContent()); }
    return o; }
  public static void main(String[] a) throws Exception {
    long t0=System.nanoTime(); Map<String,byte[]> th=Merge.unzip(Merge.read(new File(a[0]))), pk=Merge.unzip(Merge.read(new File(a[1]))), m=Merge.merge(th,pk);
    System.out.println("merge ms "+(System.nanoTime()-t0)/1000000);
    int strings=0,missing=0,lostRes=0,lostFiles=0,mods=0,bad=0;
    for(String n:pk.keySet()){ if(n.contains("/")||n.equals("description.xml"))continue; mods++; Map<String,byte[]> p=Merge.unzip(pk.get(n)), r=Merge.unzip(m.get(n));
      for(String f:p.keySet()) if(f.endsWith("theme_values.xml")) try{ Map<String,String> want=vals(p.get(f),true), got=vals(r.get(f),true); for(var e:want.entrySet()){ strings++; if(!e.getValue().equals(got.get(e.getKey()))) missing++; } }catch(Exception e){ bad++; System.out.println("bad "+n+" "+f+" "+e); } }
    for(String n:th.keySet()){ if(!m.containsKey(n)) lostFiles++; byte[] x=th.get(n); if(x.length<3||x[0]!='P')continue; Map<String,byte[]> p=Merge.unzip(x), r=Merge.unzip(m.get(n));
      for(String f:p.keySet()){ if(!r.containsKey(f)) lostFiles++; else if(!f.endsWith("theme_values.xml")){ if(!Arrays.equals(p.get(f),r.get(f))) lostFiles++; } else try{ var w=vals(p.get(f),false); var g=vals(r.get(f),false); for(var e:w.entrySet()) if(!e.getValue().equals(g.get(e.getKey()))) lostRes++; }catch(Exception e){ bad++; System.out.println("bad theme "+n+" "+f+" "+e);} } }
    System.out.println("modules "+mods+" strings "+strings+" missing "+missing+" theme resources lost "+lostRes+" theme files lost/changed "+lostFiles+" unparsable "+bad);
    File d=new File(a[2]); String id=Merge.stage(m,d,"/storage/x"); long n=java.nio.file.Files.walk(d.toPath()).filter(q->q.toString().endsWith(".mrm")).count(); System.out.println("staged "+id+" metas "+n);
    var c=Class.forName("vn.toiuuxiaomi.Adb").getDeclaredMethod("selfSigned",java.security.KeyPair.class); c.setAccessible(true); var g=java.security.KeyPairGenerator.getInstance("RSA"); g.initialize(2048); var kp=g.generateKeyPair();
    var cert=(java.security.cert.X509Certificate)java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream((byte[])c.invoke(null,(Object)kp))); cert.verify(kp.getPublic()); cert.checkValidity(); System.out.println("certificate ok "+cert.getSubjectX500Principal());
  } }