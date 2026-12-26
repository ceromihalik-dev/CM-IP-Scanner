package de.cm.ipscanner;

import android.system.ErrnoException;
import android.system.Os;
import android.system.StructPollfd;
import java.io.FileDescriptor;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import static android.system.OsConstants.*;

final class WifiProbe implements ScanRun.Probe {
    private final WifiLan lan;
    private final SecureRandom rng = new SecureRandom();

    WifiProbe(WifiLan lan) { this.lan = lan; }

    @Override public long ping(String ip, int timeout) throws IOException {
        if (!lan.plan.containsHost(ip) || lan.plan.local.equals(ip)) throw new SecurityException();
        InetAddress target = InetAddress.getByName(ip);
        FileDescriptor fd = null;
        try {
            // Der Kernel setzt die ICMP-Kennung und die Prüfsumme des Ping-Sockets.
            fd = Os.socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP);
            lan.network.bindSocket(fd);
            Os.setsockoptInt(fd, IPPROTO_IP, IP_TTL, 1);
            Os.connect(fd, target, 0);
            long token = rng.nextLong();
            byte[] request = ByteBuffer.allocate(16).put((byte)8).put((byte)0)
                    .putShort((short)0).putShort((short)0).putShort((short)1).putLong(token).array();
            StructPollfd p = new StructPollfd();
            p.fd = fd;
            p.events = (short) POLLIN;
            byte[] reply = new byte[64];
            long start = System.nanoTime();
            if (Os.write(fd, request, 0, request.length) != request.length) throw new IOException();
            if (Os.poll(new StructPollfd[]{p}, timeout) <= 0 || (p.revents & POLLIN) == 0) return -1;
            int n = Os.read(fd, reply, 0, reply.length);
            long elapsed = System.nanoTime() - start;
            if (n != request.length || reply[0] != 0 || reply[1] != 0 ||
                    ByteBuffer.wrap(reply).getLong(8) != token) return -1;
            return Math.max(1, elapsed / 1000);
        } catch (ErrnoException e) {
            if (e.errno == EAGAIN || e.errno == EINTR || e.errno == EHOSTUNREACH
                    || e.errno == ECONNREFUSED || e.errno == ETIMEDOUT) return -1;
            if (e.errno == EACCES || e.errno == EPERM) throw new SecurityException(e);
            throw new IOException(e);
        } finally {
            if (fd != null) try { Os.close(fd); } catch (ErrnoException ignored) {}
        }
    }

    @Override public String lookup(String ip) {
        if (!lan.localDns || !lan.plan.containsHost(ip) || ip.equals(lan.plan.local)
                || Thread.currentThread().isInterrupted()) return "";
        int id = rng.nextInt(65536);
        try (DatagramSocket socket = new DatagramSocket(null)) {
            lan.network.bindSocket(socket);
            socket.connect(InetAddress.getByName(lan.gateway), 53);
            socket.setSoTimeout(430);
            byte[] q = LocalName.query(ip, id);
            socket.send(new DatagramPacket(q, q.length));
            byte[] data = new byte[1536];
            DatagramPacket packet = new DatagramPacket(data, data.length);
            socket.receive(packet);
            return LocalName.answer(data, packet.getLength(), ip, id);
        } catch (IOException | RuntimeException error) {
            return ""; // Ein fehlender DNS-Eintrag ändert nichts am Ping-Ergebnis.
        }
    }
}
