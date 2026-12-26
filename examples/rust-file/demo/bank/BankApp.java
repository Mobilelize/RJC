package demo.bank;

import dev.rjc.rust.Panic;
import dev.rjc.rust.RustException;
import java.util.Arrays;

/** Holds Rust values whose fields are private to Rust. */
public final class BankApp {
    private BankApp() {}

    public static void main(String[] args) throws Exception {
        try (Account ann = Account.of("Ann"); Account bob = Account.parse("Bob=50").unwrap()) {
            ann.pay(30, "gift").pay(12, "gift");
            System.out.println(ann.owner() + " " + ann.balance() + " " + Arrays.toString(ann.payments("gift").unwrap()) + " " + ann.payments("none") + " " + Arrays.toString(ann.week()));
            System.out.println(ann.send(bob, 40) + " " + bob.balance() + " " + ann.richer(bob) + " " + ann.richer(ann) + " " + Bank.total(bob, new long[] {1, 2}));
            fails(() -> ann.send(bob, 40));
            fails(() -> ann.send(ann, 1));
            fails(() -> ann.pay(1, null));
            fails(ann::lose);
            System.out.println(ann.balance() + " " + Account.parse("Bob") + " " + Bank.alive());

            Account both = bob.merged(Account.of("Cid").pay(5, "gift"));
            System.out.println(both.owner() + " " + both.balance() + " " + Bank.alive());
            fails(bob::balance);
            fails(() -> both.merged(both));
            Thread other = new Thread(() -> {
                try {
                    both.balance();
                } catch (RuntimeException failure) {
                    System.out.println(failure.getMessage());
                }
            });
            other.start();
            other.join();
            both.close();
            both.close();
            fails(both::balance);
        }
        try (Ticket ticket = Ticket.of(7); Ticket copy = ticket.copy()) {
            System.out.println(copy.copies() + " " + Bank.alive());
        }
        fails(() -> Ticket.of(-1));
        // Not closed: the garbage collector finds it.
        for (int index = 0; index < 1000; index++) Account.of("lost");
        for (int index = 0; index < 200 && Bank.alive() > 0; index++) {
            System.gc();
            Thread.sleep(10);
        }
        System.out.println(Bank.alive());
    }

    private static void fails(Runnable call) {
        try {
            call.run();
            System.out.println("no failure");
        } catch (Panic | RustException | IllegalArgumentException | IllegalStateException | NullPointerException failure) {
            System.out.println(failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
    }
}
