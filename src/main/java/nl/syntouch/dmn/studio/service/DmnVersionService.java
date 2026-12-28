package nl.syntouch.dmn.studio.service;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import lombok.RequiredArgsConstructor;
import nl.syntouch.dmn.studio.model.DMN;
import nl.syntouch.dmn.studio.model.DMNVersion;
import nl.syntouch.dmn.studio.model.composites.DMNVersionId;
import nl.syntouch.dmn.studio.model.dto.dmn.DMNUpdateFileDTO;
import nl.syntouch.dmn.studio.model.dto.dmn.DMNVersionCreateDTO;
import nl.syntouch.dmn.studio.model.dto.dmn.DMNVersionUpdateDTO;
import nl.syntouch.dmn.studio.repository.DmnRepository;
import nl.syntouch.dmn.studio.repository.DmnVersionRepository;

@Transactional
@RequiredArgsConstructor
@ApplicationScoped
public class DmnVersionService {

    private final SecurityIdentity identity;
    private final DmnRepository dmnRepository;
    private final DmnVersionRepository dmnVersionRepository;

    public DMNVersion addVersion(Long dmnId, DMNVersionCreateDTO versionDTO) {
        DMN dmn = dmnRepository.findByIdOptional(dmnId).orElseThrow(() -> new NotFoundException("DMN not found"));
        // Read the number before the check: a version added in between is then either seen by the check or has the same key.
        Long nextVersion = dmnVersionRepository.getNextVersion(dmnId);
        boolean hasOpenVersion = dmnVersionRepository.count("dmn.id = ?1 and status < 4", dmnId) > 0; // Concept or under review
        if (hasOpenVersion) throw new WebApplicationException("DMN already has a version in concept or under review", 409);

        DMNVersion version = new DMNVersion();
        version.setVersion(nextVersion);
        version.setDmn(dmn);
        version.setFileBlob(versionDTO.fileBlob());
        version.setCreatedBy(identity.getPrincipal().getName());
        version.setModifiedBy(identity.getPrincipal().getName());
        dmnVersionRepository.persist(version);
        return version;
    }

    public DMNVersion getDmnVersion(Long dmnId, Long versionId) {
        return dmnVersionRepository.findByIdOptional(new DMNVersionId(dmnId, versionId)).orElseThrow(() -> new NotFoundException("DMN Version not found"));
    }

    public void updateFile(Long dmnId, Long versionId, DMNUpdateFileDTO versionDTO) {
        DMNVersion dmnVersion = dmnVersionRepository.findByIdOptional(new DMNVersionId(dmnId, versionId)).orElseThrow(() -> new NotFoundException("DMN Version not found"));
        dmnVersion.setFileBlob(versionDTO.fileBlob());
        dmnVersion.setModifiedBy(identity.getPrincipal().getName());
        dmnVersion.persist();
    }
}
