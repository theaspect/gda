package core;

public class Repo {
    public Model find(String id) {
        return new Entry().wrap(id);
    }

    static class Entry {
        Model wrap(String id) {
            return new Model(id);
        }
    }
}
