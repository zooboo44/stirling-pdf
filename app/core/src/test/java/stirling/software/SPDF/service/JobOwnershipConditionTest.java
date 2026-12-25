package stirling.software.SPDF.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import stirling.software.common.service.JobOwnershipService;

class JobOwnershipConditionTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withUserConfiguration(
                            JobOwnershipServiceImpl.class, NoOpJobOwnershipService.class);

    /** Without an ownership service, everyone may read and delete everyone's jobs. */
    @ParameterizedTest
    @CsvSource({"true, true", "yes, true", "on, true", "1, true", "no, false", "false, false"})
    void followsEverySpellingThatTurnsLoginOn(String value, boolean owned) {
        runner.withPropertyValues("security.enableLogin=" + value)
                .run(
                        context ->
                                assertThat(context.getBean(JobOwnershipService.class))
                                        .isInstanceOf(
                                                owned
                                                        ? JobOwnershipServiceImpl.class
                                                        : NoOpJobOwnershipService.class));
        runner.run(context -> assertThat(context).hasSingleBean(NoOpJobOwnershipService.class));
    }
}
