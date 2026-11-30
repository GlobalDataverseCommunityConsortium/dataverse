package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.DatasetVersion;
import edu.harvard.iq.dataverse.DatasetVersion.VersionState;
import edu.harvard.iq.dataverse.FileErasure;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import jakarta.json.JsonObject;
import jakarta.ws.rs.core.MediaType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ErasedFilesExceptionTest {

    private static final Instant ERASED_ON = Instant.parse("2026-01-02T03:04:05Z");

    private DataFile dataFile(long id, boolean erased) {
        DataFile dataFile = new DataFile();
        dataFile.setId(id);
        dataFile.setFileMetadatas(new ArrayList<>());
        if (erased) {
            FileErasure erasure = new FileErasure(dataFile, null, "confidential reason", false);
            erasure.setErasedOn(Date.from(ERASED_ON));
            dataFile.setFileErasure(erasure);
        }
        return dataFile;
    }

    private void addVersion(DataFile dataFile, long major, VersionState state, String directory, String label) {
        DatasetVersion version = new DatasetVersion();
        version.setVersionState(state);
        version.setVersionNumber(major);
        version.setMinorVersionNumber(0L);
        FileMetadata fileMetadata = new FileMetadata();
        fileMetadata.setDatasetVersion(version);
        fileMetadata.setDirectoryLabel(directory);
        fileMetadata.setLabel(label);
        fileMetadata.setDataFile(dataFile);
        dataFile.getFileMetadatas().add(fileMetadata);
    }

    private JsonObject body(ErasedFilesException ex) {
        assertEquals(410, ex.getResponse().getStatus());
        assertEquals(MediaType.APPLICATION_JSON_TYPE, ex.getResponse().getMediaType());
        return JsonUtil.getJsonObject((String) ex.getResponse().getEntity());
    }

    @Test
    void does_not_throw_if_no_file_is_erased() {
        assertDoesNotThrow(() -> ErasedFilesException.throwIfErased(dataFile(1, false)));
        assertDoesNotThrow(() -> ErasedFilesException.throwIfAnyErased(List.of(dataFile(1, false), dataFile(2, false))));
        assertDoesNotThrow(() -> ErasedFilesException.throwIfAnyErased(List.of()));
    }

    @Test
    void lists_all_erased_files_and_only_these() {
        List<DataFile> files = List.of(dataFile(1, false), dataFile(2, true), dataFile(3, false), dataFile(4, true));
        JsonObject body = body(assertThrows(ErasedFilesException.class, () -> ErasedFilesException.throwIfAnyErased(files)));
        assertEquals("ERROR", body.getString("status"));
        assertEquals(List.of(2, 4), body.getJsonArray("erasedFiles").getValuesAs(JsonObject.class).stream().map(f -> f.getInt("id")).toList());
    }

    @Test
    void describes_a_single_file() {
        DataFile file = dataFile(2, true);
        addVersion(file, 1, VersionState.RELEASED, "data", "measurements.csv");
        JsonObject body = body(assertThrows(ErasedFilesException.class, () -> ErasedFilesException.throwIfErased(file)));
        assertEquals("Datafile 2 has been erased.", body.getString("message"));
        JsonObject erased = body.getJsonArray("erasedFiles").getJsonObject(0);
        assertEquals("data/measurements.csv", erased.getString("path"));
        assertEquals("2026-01-02T03:04:05Z", erased.getString("erasedOn"));
    }

    @Test
    void path_is_that_of_the_latest_released_version() {
        DataFile file = dataFile(2, true);
        addVersion(file, 1, VersionState.RELEASED, null, "old.csv");
        addVersion(file, 2, VersionState.RELEASED, null, "new.csv");
        addVersion(file, 3, VersionState.DEACCESSIONED, null, "deaccessioned.csv");
        JsonObject body = body(assertThrows(ErasedFilesException.class, () -> ErasedFilesException.throwIfErased(file)));
        assertEquals("new.csv", body.getJsonArray("erasedFiles").getJsonObject(0).getString("path"));
    }

    @Test
    void path_is_not_included_if_there_is_no_released_version() {
        DataFile file = dataFile(2, true);
        addVersion(file, 1, VersionState.DEACCESSIONED, null, "hidden.csv");
        JsonObject body = body(assertThrows(ErasedFilesException.class, () -> ErasedFilesException.throwIfErased(file)));
        assertFalse(body.getJsonArray("erasedFiles").getJsonObject(0).containsKey("path"));
    }

    @Test
    void reason_is_not_included() {
        JsonObject body = body(assertThrows(ErasedFilesException.class, () -> ErasedFilesException.throwIfErased(dataFile(2, true))));
        assertFalse(body.toString().contains("confidential"));
    }
}
