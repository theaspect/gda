package app;

import core.AppOnly;
import core.Limits;
import core.Model;
import core.Repo;
import core.Tag;

import java.util.ArrayList;
import java.util.List;

public class Service {
    private final Repo repo = new Repo();
    private final List<Tag> tags = new ArrayList<>();

    public String run() {
        Model model = repo.find("1");
        return AppOnly.format(model.id) + Math.min(tags.size(), Limits.MAX);
    }
}
