package com.chua.starter.server.support.service.impl;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** 单次诊断脚本构建器；内存执行，不写共享临时文件，不拼接用户终端命令。 */
final class ArthasTelnetCommand {
    private ArthasTelnetCommand() {
    }

    static String command(boolean windows, String pidFile, int port, String command, int seconds, String marker) {
        return (windows ? "python" : "python3") + " -c \"exec(__import__('base64').b64decode('"
                + encode(SCRIPT) + "'))\" " + (pidFile.isBlank() ? "-" : encode(pidFile)) + " " + port + " " + encode(command)
                + " " + seconds + " " + marker;
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    /** 每次会话都在服务端限时；客户端离开页面不影响此期限。 */
    private static final String SCRIPT = """
            import base64, os, re, socket, subprocess, sys, time
            pid_file='' if sys.argv[1]=='-' else base64.b64decode(sys.argv[1]).decode('utf-8')
            port=int(sys.argv[2]); cmd=base64.b64decode(sys.argv[3]); budget=int(sys.argv[4]); marker=sys.argv[5]
            def fail(message):
                print(message); print(marker+' FAILED'); sys.exit(2)
            expected='[0-9]+'
            if pid_file:
                try:
                    with open(pid_file, encoding='utf-8-sig') as f: expected=f.read().strip()
                    if not re.fullmatch(r'[1-9][0-9]*', expected): fail('Invalid project app.pid')
                    if os.name=='nt':
                        probe=subprocess.run(['powershell','-NoProfile','-Command',
                            '(Get-NetTCPConnection -State Listen -LocalPort '+str(port)+' -ErrorAction Stop).OwningProcess'],
                            capture_output=True, timeout=4)
                        owners=set(re.findall(r'(?m)^\\s*([0-9]+)\\s*$', probe.stdout.decode(errors='replace')))
                    else:
                        probe=subprocess.run(['ss','-ltnp','sport = :'+str(port)], capture_output=True, timeout=4)
                        owners=set(re.findall(r'pid=([0-9]+)', probe.stdout.decode(errors='replace')))
                    if probe.returncode!=0 or owners!={expected}: fail('Arthas port owner does not match project app.pid')
                except Exception as e: fail('Target verification failed: '+str(e))
            sock=None; pending=bytearray(); output=bytearray(); limit=131072
            ansi=re.compile(rb'\\x1b\\[[0-?]*[ -/]*[@-~]')
            prompt=re.compile(rb'\\[arthas@'+expected.encode()+rb'\\][^\\r\\n]*[>$] ?$')
            def read_chunk():
                data=sock.recv(8192)
                if not data: raise ConnectionError('Arthas connection closed')
                pending.extend(data); text=bytearray()
                while pending:
                    if pending[0]!=255:
                        text.append(pending.pop(0)); continue
                    if len(pending)<2: break
                    verb=pending[1]
                    if verb==255: text.append(255); del pending[:2]; continue
                    if verb in (251,252,253,254):
                        if len(pending)<3: break
                        if verb in (251,253): sock.sendall(bytes([255,254 if verb==251 else 252,pending[2]]))
                        del pending[:3]; continue
                    if verb==250:
                        end=pending.find(bytes([255,240]),2)
                        if end<0: break
                        del pending[:end+2]; continue
                    del pending[:2]
                return bytes(text)
            def until_prompt(seconds, sink):
                deadline=time.monotonic()+seconds; tail=bytearray()
                while time.monotonic()<deadline:
                    sock.settimeout(max(0.05,min(0.5,deadline-time.monotonic())))
                    try: chunk=read_chunk()
                    except socket.timeout: continue
                    sink.extend(chunk[:max(0,limit-len(sink))]); tail.extend(chunk); del tail[:-2048]
                    if prompt.search(ansi.sub(b'',tail)): return True
                    if len(sink)>=limit: return False
                return False
            completed=False; interrupted=False
            try:
                sock=socket.create_connection(('127.0.0.1',port),timeout=3)
                if not until_prompt(3,bytearray()): fail('Arthas prompt/PID was not confirmed')
                sock.sendall(cmd+b'\\n')
                completed=until_prompt(budget,output)
            except ConnectionError as e:
                completed=cmd in (b'stop',b'shutdown')
                if not completed: print('Diagnostic transport error: '+str(e))
            except Exception as e:
                print('Diagnostic transport error: '+str(e))
            finally:
                if sock:
                    if not completed:
                        try:
                            sock.sendall(b'\\x03'); interrupted=until_prompt(3,bytearray())
                        except Exception: pass
                    sock.close()
            sys.stdout.write(ansi.sub(b'',output).decode('utf-8',errors='replace'))
            print('\\n'+marker+(' COMPLETED' if completed else ' INTERRUPTED' if interrupted else ' UNCONFIRMED'))
            sys.exit(0 if completed or interrupted else 2)
            """;
}
