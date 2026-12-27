package org.icarus.kittysnap.bridge;

import org.icarus.kittysnap.config.ConfigurationManager;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 注册群组
 */
public final class GroupRegistry {
    private final ConfigurationManager cfg;
    private volatile Set<Long> groups;

    public GroupRegistry(ConfigurationManager cfg) {
        this.cfg = cfg;
        reload();
    }

    public void reload() {
        groups = Set.copyOf(cfg.getConfig().getGroups());
    }

    public Set<Long> groups() {
        return groups;
    }

    public boolean add(long id) {
        return update(id, true);
    }

    public boolean remove(long id) {
        return update(id, false);
    }

    private boolean update(long id, boolean add) {
        var config = cfg.getConfig();
        var previous = config.getGroups();
        var next = new LinkedHashSet<>(previous);
        boolean changed = add ? next.add(id) : next.remove(id);
        if (!changed) return false;

        config.groups = new ArrayList<>(next);
        try {
            cfg.saveConfig();
        } catch (RuntimeException error) {
            config.groups = previous;
            throw error;
        }
        groups = Set.copyOf(next);
        return true;
    }
}
