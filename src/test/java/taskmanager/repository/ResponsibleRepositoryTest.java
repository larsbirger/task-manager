package taskmanager.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import taskmanager.model.Responsible;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class ResponsibleRepositoryTest {

    @Autowired
    private ResponsibleRepository responsibleRepository;

    @Test
    void saveAndFindAllOrderedByNameAsc() {
        responsibleRepository.save(new Responsible("Charlie"));
        responsibleRepository.save(new Responsible("Alice"));
        responsibleRepository.save(new Responsible("Bob"));
        responsibleRepository.flush();

        List<Responsible> people = responsibleRepository.findAllByOrderByNameAsc();

        assertThat(people)
                .extracting(Responsible::getName)
                .containsExactly("Alice", "Bob", "Charlie");
    }

    @Test
    void findByNameIgnoreCaseFindsMatchingPerson() {
        Responsible saved = responsibleRepository.saveAndFlush(new Responsible("Alice"));

        Optional<Responsible> found = responsibleRepository.findByNameIgnoreCase("aLiCe");

        assertThat(found).isPresent();
        assertThat(found.get().getId()).isEqualTo(saved.getId());
    }

    @Test
    void saveRejectsDuplicateName() {
        responsibleRepository.saveAndFlush(new Responsible("Alice"));

        assertThatThrownBy(() -> responsibleRepository.saveAndFlush(new Responsible("Alice")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void saveRejectsNullName() {
        assertThatThrownBy(() -> responsibleRepository.saveAndFlush(new Responsible(null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
