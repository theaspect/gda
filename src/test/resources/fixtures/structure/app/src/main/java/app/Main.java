package app;

public class Main implements Runnable {
    public static void main(String[] args) {
        new Main().run();
    }

    public void run() {
        new Service().run();
    }
}
