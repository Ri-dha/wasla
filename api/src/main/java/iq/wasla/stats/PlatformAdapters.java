package iq.wasla.stats;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import iq.wasla.profiles.Platform;

/** The adapter of each platform that has one. A platform without an adapter cannot be connected. */
public final class PlatformAdapters {

    private final Map<Platform, PlatformAdapter> byPlatform = new EnumMap<>(Platform.class);

    public PlatformAdapters(Collection<? extends PlatformAdapter> adapters) {
        for (PlatformAdapter adapter : adapters) {
            if (byPlatform.putIfAbsent(adapter.platform(), adapter) != null) {
                throw new IllegalStateException("Two adapters are configured for " + adapter.platform().json());
            }
        }
    }

    public Optional<PlatformAdapter> find(Platform platform) {
        return Optional.ofNullable(byPlatform.get(platform));
    }

    public List<Platform> connectable() {
        return List.copyOf(byPlatform.keySet());
    }

    public boolean simulated(Platform platform) {
        return byPlatform.get(platform) instanceof FakePlatformAdapter;
    }
}
