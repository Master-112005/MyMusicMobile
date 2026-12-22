package com.myplayer.music;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A loopback-only TCP relay for the built-in Tailscale node.
 *
 * <p>Android's WebView and {@code CapacitorHttp} cannot be pointed at a SOCKS5
 * proxy, so this relay accepts plain TCP connections on {@code 127.0.0.1} and
 * forwards every byte to the one HomeTunes Tailscale target through tsnet's
 * authenticated SOCKS5 proxy. HTTP, Range requests and HTTPS all pass through
 * unmodified; nothing is parsed or buffered beyond a 64 KiB copy buffer, so a
 * song is never loaded into memory.
 */
final class TailscaleRelay {

    private static final int MAX_CONNECTIONS = 512;
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final int PROXY_HANDSHAKE_TIMEOUT_MS = 25_000;

    private final int proxyPort;
    private final String proxyUser;
    private final String proxyPassword;
    private final ExecutorService workers = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "mymusic-tailscale-relay");
        thread.setDaemon(true);
        return thread;
    });
    private final Set<Socket> sockets = ConcurrentHashMap.newKeySet();
    private final AtomicInteger connections = new AtomicInteger();

    private volatile String targetHost;
    private volatile int targetPort;
    private volatile byte[] targetAddress;
    private volatile ServerSocket serverSocket;
    private volatile boolean running;

    TailscaleRelay(int proxyPort, String proxyUser, String proxyPassword, String targetHost, int targetPort) {
        this.proxyPort = proxyPort;
        this.proxyUser = proxyUser;
        this.proxyPassword = proxyPassword;
        setTarget(targetHost, targetPort);
    }

    void setTarget(String host, int port) {
        byte[] address = parseIpv4(host);
        if (address == null) throw new IllegalArgumentException("Target must be an IPv4 Tailscale address");
        // Defense in depth: the relay may only ever reach Tailscale's CGNAT
        // range 100.64.0.0/10, never a LAN or public address.
        int first = address[0] & 0xff;
        int second = address[1] & 0xff;
        if (first != 100 || second < 64 || second > 127) {
            throw new IllegalArgumentException("Target must be in 100.64.0.0/10");
        }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Invalid target port");
        this.targetHost = host;
        this.targetPort = port;
        this.targetAddress = address;
    }

    void start() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 128);
        serverSocket = socket;
        running = true;
        Thread acceptThread = new Thread(() -> acceptLoop(socket), "mymusic-tailscale-relay-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    boolean isRunning() {
        ServerSocket socket = serverSocket;
        return running && socket != null && !socket.isClosed();
    }

    int getPort() {
        ServerSocket socket = serverSocket;
        return isRunning() && socket != null ? socket.getLocalPort() : 0;
    }

    String getTargetHost() {
        return targetHost;
    }

    int getTargetPort() {
        return targetPort;
    }

    void stop() {
        running = false;
        ServerSocket socket = serverSocket;
        serverSocket = null;
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        for (Socket client : sockets) closeQuietly(client);
        sockets.clear();
        workers.shutdownNow();
    }

    private void acceptLoop(ServerSocket server) {
        while (running) {
            Socket client;
            try {
                client = server.accept();
            } catch (IOException error) {
                if (!running || server.isClosed()) break;
                continue;
            }
            if (connections.incrementAndGet() > MAX_CONNECTIONS) {
                connections.decrementAndGet();
                closeQuietly(client);
                continue;
            }
            sockets.add(client);
            try {
                workers.execute(() -> handleClient(client));
            } catch (RejectedExecutionException error) {
                sockets.remove(client);
                connections.decrementAndGet();
                closeQuietly(client);
            }
        }
    }

    private void handleClient(Socket client) {
        Socket upstream = null;
        boolean handedOff = false;
        try {
            if (!running) throw new IOException("Relay stopped");
            client.setTcpNoDelay(true);
            client.setKeepAlive(true);

            upstream = new Socket();
            sockets.add(upstream);
            upstream.setTcpNoDelay(true);
            upstream.setKeepAlive(true);
            upstream.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), proxyPort), 10_000);
            if (!running) throw new IOException("Relay stopped");

            byte[] address = targetAddress;
            int port = targetPort;
            if (address == null || port < 1) throw new IOException("No relay target");
            socks5Connect(upstream, address, port, proxyUser, proxyPassword);

            if (!running) throw new IOException("Relay stopped");
            client.setSoTimeout(0);
            upstream.setSoTimeout(0);

            final Socket upstreamSocket = upstream;
            final Socket clientSocket = client;
            try {
                workers.execute(() -> pump(clientSocket, upstreamSocket));
            } catch (RejectedExecutionException error) {
                throw new IOException("Relay is shutting down", error);
            }
            handedOff = true;

            // The handler thread pumps the response direction; a worker pumps
            // the request direction. Both only copy bytes and half-close on EOF.
            pump(upstreamSocket, clientSocket);
        } catch (IOException ignored) {
            // Fall through to cleanup below.
        } catch (Throwable ignored) {
            // A malformed client must never take the relay down.
        } finally {
            sockets.remove(client);
            sockets.remove(upstream);
            closeQuietly(upstream);
            closeQuietly(client);
            connections.decrementAndGet();
            if (!handedOff) {
                // No request pump was started, so nothing else references the sockets.
            }
        }
    }

    private static void pump(Socket from, Socket to) {
        byte[] buffer = new byte[BUFFER_SIZE];
        try {
            InputStream input = from.getInputStream();
            OutputStream output = to.getOutputStream();
            int read;
            while ((read = input.read(buffer)) != -1) {
                output.write(buffer, 0, read);
            }
            try {
                to.shutdownOutput();
            } catch (IOException ignored) {
            }
        } catch (IOException error) {
            // Wake the opposite direction; the handler's finally closes both.
            closeQuietly(to);
        }
    }

    private static void socks5Connect(Socket socket, byte[] address, int port, String user, String password) throws IOException {
        socket.setSoTimeout(PROXY_HANDSHAKE_TIMEOUT_MS);
        InputStream input = socket.getInputStream();
        OutputStream output = socket.getOutputStream();

        // Method negotiation: username/password only (tsnet's proxy requires it).
        output.write(new byte[]{0x05, 0x01, 0x02});
        output.flush();
        byte[] methodReply = new byte[2];
        readFully(input, methodReply);
        if (methodReply[0] != 0x05 || methodReply[1] != 0x02) {
            throw new IOException("SOCKS5 proxy refused username/password authentication");
        }

        byte[] userBytes = user.getBytes(StandardCharsets.UTF_8);
        byte[] passwordBytes = password.getBytes(StandardCharsets.UTF_8);
        if (userBytes.length > 255 || passwordBytes.length > 255) {
            throw new IOException("SOCKS5 credentials are too long");
        }
        byte[] auth = new byte[3 + userBytes.length + passwordBytes.length];
        auth[0] = 0x01;
        auth[1] = (byte) userBytes.length;
        System.arraycopy(userBytes, 0, auth, 2, userBytes.length);
        auth[2 + userBytes.length] = (byte) passwordBytes.length;
        System.arraycopy(passwordBytes, 0, auth, 3 + userBytes.length, passwordBytes.length);
        output.write(auth);
        output.flush();
        byte[] authReply = new byte[2];
        readFully(input, authReply);
        if (authReply[1] != 0x00) {
            throw new IOException("SOCKS5 proxy authentication failed");
        }

        // CONNECT to the single validated Tailscale IPv4 target.
        byte[] request = new byte[10];
        request[0] = 0x05;
        request[1] = 0x01;
        request[2] = 0x00;
        request[3] = 0x01;
        System.arraycopy(address, 0, request, 4, 4);
        request[8] = (byte) ((port >> 8) & 0xff);
        request[9] = (byte) (port & 0xff);
        output.write(request);
        output.flush();

        byte[] reply = new byte[4];
        readFully(input, reply);
        if (reply[0] != 0x05) throw new IOException("Invalid SOCKS5 reply");
        if (reply[1] != 0x00) {
            throw new IOException("SOCKS5 proxy could not reach HomeTunes (code " + (reply[1] & 0xff) + ")");
        }
        int addressLength;
        switch (reply[3] & 0xff) {
            case 0x01:
                addressLength = 4;
                break;
            case 0x04:
                addressLength = 16;
                break;
            case 0x03:
                int length = input.read();
                if (length < 0) throw new IOException("Truncated SOCKS5 reply");
                addressLength = length;
                break;
            default:
                throw new IOException("Unsupported SOCKS5 address type");
        }
        byte[] ignored = new byte[addressLength + 2];
        readFully(input, ignored);
        socket.setSoTimeout(0);
    }

    private static void readFully(InputStream input, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int read = input.read(buffer, offset, buffer.length - offset);
            if (read < 0) throw new IOException("Unexpected end of SOCKS5 stream");
            offset += read;
        }
    }

    private static byte[] parseIpv4(String host) {
        if (host == null) return null;
        String[] parts = host.trim().split("\\.", -1);
        if (parts.length != 4) return null;
        byte[] address = new byte[4];
        for (int index = 0; index < 4; index++) {
            String part = parts[index];
            if (part.isEmpty() || part.length() > 3) return null;
            if (part.length() > 1 && part.charAt(0) == '0') return null;
            int value = 0;
            for (int i = 0; i < part.length(); i++) {
                char c = part.charAt(i);
                if (c < '0' || c > '9') return null;
                value = value * 10 + (c - '0');
            }
            if (value > 255) return null;
            address[index] = (byte) value;
        }
        return address;
    }

    private static void closeQuietly(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
