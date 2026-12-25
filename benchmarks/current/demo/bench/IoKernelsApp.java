package demo.bench;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.Callable;

/**
 * Times IoKernels ({@code rjc}) or the same work with Java's streams ({@code java}) in the directory of the second argument: kernel, units, ns per unit,
 * result. A unit is a line, a KiB, a read, an open file or a message.
 */
public final class IoKernelsApp {
    private IoKernelsApp() {}

    private static String only = "";

    private static void time(String name, int units, Callable<Long> work) throws Exception {
        if (!name.contains(only)) return;
        long result = 0;
        long warm = System.nanoTime() + 500_000_000L;
        for (int round = 0; round < 2 || System.nanoTime() < warm; round++) result = work.call();
        ArrayList<Double> rounds = new ArrayList<>();
        long until = System.nanoTime() + 300_000_000L;
        while (rounds.size() < 7 || System.nanoTime() < until) {
            long start = System.nanoTime();
            result = work.call();
            rounds.add((System.nanoTime() - start) / (double) units);
        }
        Collections.sort(rounds);
        System.out.println(name + " " + units + " " + String.format(Locale.ROOT, "%.2f", rounds.get(rounds.size() / 2)) + " " + result);
    }

    private static long writeLines(String path, int count) throws IOException {
        byte[] one = "a line of some length\n".getBytes(StandardCharsets.UTF_8), other = "and a shorter one\n".getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(path))) {
            for (int index = 0; index < count; index++) out.write(index % 2 == 0 ? one : other);
        }
        return count;
    }

    private static long readLines(String path) throws IOException {
        long total = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(path), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) total += line.length();
        }
        return total;
    }

    private static long readAll(String path) throws IOException {
        byte[] bytes = Files.readAllBytes(new File(path).toPath());
        return bytes.length * 10L + bytes[bytes.length / 2] % 10;
    }

    private static long smallReads(String path, int count) throws IOException {
        long total = 0;
        byte[] room = new byte[64];
        try (InputStream in = new FileInputStream(path)) {
            for (int index = 0; index < count; index++) total += in.read(room) + room[5];
        }
        return total;
    }

    private static long open(String path, int count) throws IOException {
        long total = 0;
        for (int index = 0; index < count; index++) {
            try (FileInputStream in = new FileInputStream(path)) {
                total += in.getChannel().size();
            }
        }
        return total;
    }

    private static long copy(String from, String to) throws IOException {
        long count = 0;
        byte[] room = new byte[8192];
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            for (int read = in.read(room); read > 0; read = in.read(room)) {
                out.write(room, 0, read);
                count += read;
            }
        }
        return count;
    }

    private static long echo(int count, int size) throws IOException {
        long total = 0;
        byte[] message = new byte[size];
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
                Socket one = new Socket("127.0.0.1", listener.getLocalPort());
                Socket other = listener.accept()) {
            one.setTcpNoDelay(true);
            other.setTcpNoDelay(true);
            DataInputStream here = new DataInputStream(one.getInputStream()), there = new DataInputStream(other.getInputStream());
            for (int index = 0; index < count; index++) {
                one.getOutputStream().write(message);
                there.readFully(message);
                message[0] = (byte) (index & 7);
                other.getOutputStream().write(message);
                here.readFully(message);
                total += message[0];
            }
        }
        return total;
    }

    public static void main(String[] args) throws Exception {
        boolean rjc = args[0].equals("rjc");
        if (args.length > 2) only = args[2];
        String path = new File(args[1], "lines.txt").getPath(), to = new File(args[1], "other.txt").getPath();
        int lines = 50_000, reads = 2000, opens = 100, echoes = 200;
        writeLines(path, lines);
        int size = (int) new File(path).length() / 1024;
        time("write-lines", lines, () -> rjc ? IoKernels.writeLines(to, lines) : writeLines(to, lines));
        time("read-lines", lines, () -> rjc ? IoKernels.readLines(path) : readLines(path));
        time("reuse-line", lines, () -> rjc ? IoKernels.reuseLine(path) : readLines(path));
        time("read-all", size, () -> rjc ? IoKernels.readAll(path) : readAll(path));
        time("small-reads", reads, () -> rjc ? IoKernels.smallReads(path, reads) : smallReads(path, reads));
        time("open", opens, () -> rjc ? IoKernels.open(path, opens) : open(path, opens));
        time("copy", size, () -> rjc ? IoKernels.copy(path, to) : copy(path, to));
        time("echo-64", echoes, () -> rjc ? IoKernels.echo(echoes, 64) : echo(echoes, 64));
        time("echo-32k", echoes, () -> rjc ? IoKernels.echo(echoes, 32768) : echo(echoes, 32768));
    }
}
