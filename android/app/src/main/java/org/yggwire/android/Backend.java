package org.yggwire.android;
final class Backend implements AutoCloseable{
 private final org.yggwire.mobile.Session session;
 static boolean available(){try{Class.forName("org.yggwire.mobile.Mobile");return true;}catch(Throwable e){return false;}}
 Backend(String raw,String seed)throws Exception{session=org.yggwire.mobile.Mobile.newSession(raw,seed);}
 void waitPeers()throws Exception{session.waitPeers();}
 void probe()throws Exception{session.probe();}
 void startTun(int fd)throws Exception{session.startTun(fd);}
 String address(){return session.address();}
 String diagnostics(){return session.diagnostics();}
 public void close(){session.close();}
}
