package app;

import core.AppOnly;
import core.Model;
import core.Repo;

public class Service {
    private final Repo repo = new Repo();

    public String run() {
        Model model = repo.find("1");
        return AppOnly.format(model.id);
    }
}
