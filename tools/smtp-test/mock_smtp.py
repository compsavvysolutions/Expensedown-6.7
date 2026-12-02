import socketserver,base64,sys,json
RESULT="/tmp/smtp_result.json"
class H(socketserver.StreamRequestHandler):
    def w(self,s): self.wfile.write((s+"\r\n").encode()); self.wfile.flush()
    def handle(self):
        log=[];self.w("220 mock ESMTP")
        user=pw=mailfrom=rcpt=None;data=[]
        while True:
            line=self.rfile.readline()
            if not line:break
            cmd=line.decode().rstrip("\r\n");log.append(cmd[:60])
            u=cmd.upper()
            if u.startswith("EHLO"):self.w("250-mock\r\n250-AUTH LOGIN\r\n250 8BITMIME")
            elif u=="AUTH LOGIN":
                self.w("334 VXNlcm5hbWU6");user=base64.b64decode(self.rfile.readline().strip()).decode()
                self.w("334 UGFzc3dvcmQ6");pw=base64.b64decode(self.rfile.readline().strip()).decode()
                self.w("235 ok" if pw=="app-pass-123" else "535 bad")
            elif u.startswith("MAIL FROM"):mailfrom=cmd[10:];self.w("250 ok")
            elif u.startswith("RCPT TO"):rcpt=cmd[8:];self.w("250 ok")
            elif u=="DATA":
                self.w("354 go");
                while True:
                    l=self.rfile.readline().decode()
                    if l=="." +"\r\n":break
                    data.append(l[1:] if l.startswith("..") else l)
                self.w("250 queued")
            elif u=="QUIT":self.w("221 bye");break
        json.dump(dict(user=user,pw=pw,mailfrom=mailfrom,rcpt=rcpt,data="".join(data),log=log),open(RESULT,"w"))
socketserver.TCPServer.allow_reuse_address=True
with socketserver.TCPServer(("127.0.0.1",2525),H) as s: s.handle_request()
