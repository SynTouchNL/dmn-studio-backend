package nl.syntouch.dmn.studio.service;

import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import nl.syntouch.dmn.studio.model.DMN;
import nl.syntouch.dmn.studio.model.DMNVersion;
import nl.syntouch.dmn.studio.model.Domain;
import nl.syntouch.dmn.studio.model.composites.DMNVersionId;
import nl.syntouch.dmn.studio.model.dto.dmn.DMNUpdateFileDTO;
import nl.syntouch.dmn.studio.model.dto.dmn.DMNVersionCreateDTO;
import nl.syntouch.dmn.studio.repository.DmnRepository;
import nl.syntouch.dmn.studio.repository.DmnVersionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.security.Principal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@QuarkusTest
@DisplayName("DMN Version Service Tests")
class DmnVersionServiceTest {

    @InjectMock
    DmnRepository dmnRepository;

    @InjectMock
    DmnVersionRepository dmnVersionRepository;

    @InjectMock
    SecurityIdentity securityIdentity;

    @Inject
    DmnVersionService dmnVersionService;

    private DMN testDmn;

    @BeforeEach
    @Transactional
    void setup() {
        // Persist a test Domain first (required by DMN)
        Domain testDomain = new Domain();
        testDomain.setName("Test Domain");
        testDomain.setActive(true);
        testDomain.setOwner("Test Owner");
        testDomain.setModifiedDate(Instant.now());
        testDomain.setCreatedBy("Test User");
        testDomain.setModifiedBy("Test User");
        testDomain.setCreatedDate(Instant.now());
        testDomain.persist();

        // Persist a test DMN to the database to satisfy foreign key constraints
        testDmn = new DMN();
        testDmn.setName("Test DMN");
        testDmn.setOwner("Test Owner");
        testDmn.setDomain(testDomain);
        testDmn.persist();
    }

    private void loginAs(String username) {
        Principal principal = mock();
        when(principal.getName()).thenReturn(username);
        when(securityIdentity.getPrincipal()).thenReturn(principal);
    }

    @Test
    @DisplayName("Should create new version when DMN exists")
    void addVersionCreatesNewVersionWhenDmnExists() {
        Long dmnId = 1L;
        DMN dmn = new DMN();
        DMNVersionCreateDTO versionDTO = createVersionCreateDTO(dmnId, "createdBy");
        loginAs("createdBy");
        when(dmnRepository.findByIdOptional(dmnId)).thenReturn(Optional.of(dmn));
        when(dmnVersionRepository.getNextVersion(dmnId)).thenReturn(2L);

        DMNVersion result = dmnVersionService.addVersion(dmnId, versionDTO);

        assertNotNull(result);
        assertEquals(2L, result.getVersion());
        assertEquals(dmn, result.getDmn());
        assertArrayEquals(new byte[]{1, 2, 3}, result.getFileBlob());
        assertEquals("createdBy", result.getCreatedBy());
        verify(dmnVersionRepository).persist(result);
    }

    @Test
    @DisplayName("Should throw NotFoundException when DMN does not exist")
    void addVersionThrowsNotFoundExceptionWhenDmnDoesNotExist() {
        Long dmnId = 1L;
        DMNVersionCreateDTO versionDTO = createVersionCreateDTO(dmnId, "createdBy");
        when(dmnRepository.findByIdOptional(dmnId)).thenReturn(Optional.empty());

        assertThrows(NotFoundException.class, () -> dmnVersionService.addVersion(dmnId, versionDTO));
    }

    @Test
    @DisplayName("Should reject a new version when another version is in concept or under review")
    void addVersionRejectsNewVersionWhenOpenVersionExists() {
        Long dmnId = 1L;
        DMNVersionCreateDTO versionDTO = createVersionCreateDTO(dmnId, "createdBy");
        when(dmnRepository.findByIdOptional(dmnId)).thenReturn(Optional.of(new DMN()));
        when(dmnVersionRepository.getNextVersion(dmnId)).thenReturn(3L);
        when(dmnVersionRepository.count("dmn.id = ?1 and status < 4", dmnId)).thenReturn(1L);

        var exception = assertThrows(WebApplicationException.class, () -> dmnVersionService.addVersion(dmnId, versionDTO));

        assertEquals(409, exception.getResponse().getStatus());
        assertEquals("DMN already has a version in concept or under review", exception.getMessage());
        verify(dmnVersionRepository, never()).persist(any(DMNVersion.class));
    }

    @Test
    @DisplayName("Should return version when it exists")
    void getDmnVersionReturnsVersionWhenExists() {
        Long versionId = 1L;
        DMNVersion dmnVersion = createDmnVersion(versionId, 2L);
        when(dmnVersionRepository.findByIdOptional(new DMNVersionId(testDmn.getId(), versionId)))
                .thenReturn(Optional.of(dmnVersion));

        DMNVersion result = dmnVersionService.getDmnVersion(testDmn.getId(), versionId);

        assertNotNull(result);
        assertEquals(dmnVersion, result);
    }

    @Test
    @DisplayName("Should throw NotFoundException when version does not exist during get")
    void getDmnVersionThrowsNotFoundExceptionWhenVersionDoesNotExist() {
        Long dmnId = 1L;
        Long versionId = 1L;
        when(dmnVersionRepository.findByIdOptional(new DMNVersionId(dmnId, versionId)))
                .thenReturn(Optional.empty());

        assertThrows(NotFoundException.class,
                () -> dmnVersionService.getDmnVersion(dmnId, versionId));
    }

    @Test
    @Transactional
    @DisplayName("Should update file blob and modifiedBy when version exists")
    void updateFileUpdatesFileBlobAndModifiedByWhenVersionExists() {
        Long versionId = 1L;
        DMNVersion dmnVersion = createDmnVersion(versionId, 2L);
        DMNUpdateFileDTO versionDTO = createUpdateFileDTO("modifiedBy");
        loginAs("modifiedBy");
        when(dmnVersionRepository.findByIdOptional(new DMNVersionId(testDmn.getId(), versionId)))
                .thenReturn(Optional.of(dmnVersion));

        dmnVersionService.updateFile(testDmn.getId(), versionId, versionDTO);

        assertArrayEquals(new byte[]{4, 5, 6}, dmnVersion.getFileBlob());
        assertEquals("modifiedBy", dmnVersion.getModifiedBy());
    }

    @Test
    @DisplayName("Should throw NotFoundException when version does not exist during file update")
    void updateFileThrowsNotFoundExceptionWhenVersionDoesNotExist() {
        Long dmnId = 1L;
        Long versionId = 1L;
        DMNUpdateFileDTO versionDTO = createUpdateFileDTO("modifiedBy");
        when(dmnVersionRepository.findByIdOptional(new DMNVersionId(dmnId, versionId)))
                .thenReturn(Optional.empty());

        assertThrows(NotFoundException.class,
                () -> dmnVersionService.updateFile(dmnId, versionId, versionDTO));
    }

    private DMNVersion createDmnVersion(Long versionId, Long status) {
        DMNVersion dmnVersion = new DMNVersion();
        dmnVersion.setDmn(testDmn);
        dmnVersion.setVersion(versionId);
        dmnVersion.setStatus(status);
        dmnVersion.setCreatedBy("TestUser");
        dmnVersion.setFileBlob(new byte[]{1, 2, 3});
        return dmnVersion;
    }

    private static DMNVersionCreateDTO createVersionCreateDTO(Long dmnId, String createdBy) {
        return new DMNVersionCreateDTO(dmnId.intValue(), new byte[]{1, 2, 3}, createdBy);
    }

    private static DMNUpdateFileDTO createUpdateFileDTO(String modifiedBy) {
        return new DMNUpdateFileDTO(new byte[]{4, 5, 6}, modifiedBy);
    }
}
