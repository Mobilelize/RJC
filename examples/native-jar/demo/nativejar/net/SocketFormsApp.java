package demo.nativejar.net;

import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.std.net.TcpListener;
import dev.rjc.rust.std.net.TcpStream;

/** Java starts the threads and keeps the first listener; the native methods move the bytes. */
public final class SocketFormsApp {
    private SocketFormsApp() {}

    public static void main(String[] arguments) throws InterruptedException {
        TcpListener control = TcpListener.bind("127.0.0.1:0").unwrap();
        char told = control.localAddr().unwrap().port();
        long[] sum = new long[1], answers = new long[4];
        Thread server = new Thread(() -> sum[0] = SocketForms.serve(told, 4));
        server.start();
        TcpStream first = control.accept().unwrap()._0();
        byte[] number = new byte[2];
        first.readExact(SliceMutU8.of(number)).unwrap();
        Mem.drop(first);
        char port = (char) ((number[0] & 255) << 8 | number[1] & 255);
        Thread[] clients = new Thread[4];
        for (int index = 0; index < clients.length; index++) {
            int client = index;
            clients[index] = new Thread(() -> answers[client] = SocketForms.ask(port, "client " + client));
            clients[index].start();
        }
        for (Thread client : clients) client.join();
        server.join();
        for (long answer : answers) System.out.println(answer);
        System.out.println(sum[0] + " " + SocketForms.alone() + " " + SocketForms.datagrams("hello"));

        Thread writer = new Thread(() -> {
            TcpStream stream = control.accept().unwrap()._0();
            for (int line = 0; line < 1000; line++) stream.writeAll(Str.asBytes("line " + line + "\n")).unwrap();
            Mem.drop(stream);
        });
        writer.start();
        System.out.println(SocketForms.lines(told));
        writer.join();
        Mem.drop(control);
        System.out.println(SocketForms.ask(port, "nobody") < 0);
    }
}
