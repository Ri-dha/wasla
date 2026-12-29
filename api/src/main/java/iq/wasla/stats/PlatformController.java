package iq.wasla.stats;

import java.util.List;
import java.util.Locale;

import iq.wasla.common.web.ApiException;
import iq.wasla.profiles.Platform;
import iq.wasla.stats.SocialAccountViews.FakeAccountView;
import iq.wasla.stats.SocialAccountViews.FakeAccountsView;
import iq.wasla.stats.SocialAccountViews.PlatformOptionView;
import iq.wasla.stats.SocialAccountViews.PlatformsView;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Which platforms can be connected, for anyone; and the sample accounts of the fake platform's sign-in page. */
@RestController
class PlatformController {

    private final PlatformAdapters adapters;

    PlatformController(PlatformAdapters adapters) {
        this.adapters = adapters;
    }

    /** Open to everyone: the website shows the stats parts of its pages only when a platform is listed. */
    @GetMapping("/api/v1/platforms")
    PlatformsView platforms() {
        return new PlatformsView(adapters.connectable().stream()
                .map(platform -> new PlatformOptionView(platform, adapters.simulated(platform))).toList());
    }

    /** 404 {@code platform_unavailable} unless the platform is served by the fake adapter. */
    @GetMapping("/api/v1/dev/fake-platforms/{platform}/accounts")
    FakeAccountsView fakeAccounts(@PathVariable String platform) {
        FakePlatformAdapter fake = Platform.parse(platform).flatMap(adapters::find)
                .filter(FakePlatformAdapter.class::isInstance).map(FakePlatformAdapter.class::cast)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "platform_unavailable",
                        "This platform has no sample accounts"));
        List<FakeAccountView> samples = FakePlatformAdapter.SAMPLES.stream()
                .map(sample -> new FakeAccountView(sample.key(), fake.handleOf(sample.key()), fake.followersToday(sample.key()),
                        sample.behaviour().name().toLowerCase(Locale.ROOT)))
                .toList();
        return new FakeAccountsView(samples);
    }
}
