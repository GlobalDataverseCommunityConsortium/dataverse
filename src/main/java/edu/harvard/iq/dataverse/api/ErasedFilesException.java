package edu.harvard.iq.dataverse.api;

import edu.harvard.iq.dataverse.DataFile;
import edu.harvard.iq.dataverse.FileMetadata;
import edu.harvard.iq.dataverse.util.FileUtil;
import edu.harvard.iq.dataverse.util.StringUtil;
import edu.harvard.iq.dataverse.util.json.JsonUtil;
import edu.harvard.iq.dataverse.util.json.NullSafeJsonBuilder;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Collection;
import java.util.List;

/**
 * Results in a 410 (Gone) response that lists the erased files. A download that includes erased files is refused as a
 * whole, because it could otherwise be mistaken for the complete dataset. The reason for the erasure is not included,
 * as it may be confidential.
 */
class ErasedFilesException extends WebApplicationException {

    private ErasedFilesException(String message, List<DataFile> erasedFiles) {
        super(message, Response.status(Response.Status.GONE)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(toJson(message, erasedFiles).toString())
                .build());
    }

    static void throwIfErased(DataFile dataFile) {
        if (FileUtil.isErased(dataFile)) {
            throw new ErasedFilesException("Datafile " + dataFile.getId() + " has been erased.", List.of(dataFile));
        }
    }

    static void throwIfAnyErased(Collection<DataFile> dataFiles) {
        List<DataFile> erasedFiles = dataFiles.stream().filter(FileUtil::isErased).toList();
        if (!erasedFiles.isEmpty()) {
            throw new ErasedFilesException("The download would be incomplete, because the following files have been erased. "
                    + "Request only the other files, or a version of the dataset that does not include the erased files.", erasedFiles);
        }
    }

    private static JsonObject toJson(String message, List<DataFile> erasedFiles) {
        JsonArrayBuilder files = JsonUtil.createArrayBuilder();
        for (DataFile dataFile : erasedFiles) {
            NullSafeJsonBuilder file = NullSafeJsonBuilder.jsonObjectBuilder()
                    .add("id", dataFile.getId())
                    .add("persistentId", dataFile.getGlobalId() == null ? null : dataFile.getGlobalId().asString())
                    .add("path", publicPath(dataFile))
                    .add("erasedOn", dataFile.getFileErasure().getErasedOn().toInstant().toString());
            files.add(file);
        }
        return JsonUtil.createObjectBuilder()
                .add("status", "ERROR")
                .add("code", Response.Status.GONE.getStatusCode())
                .add("message", message)
                .add("erasedFiles", files)
                .build();
    }

    /**
     * The path in the latest released version, or null if there is none: the path is not public if all versions
     * with this file have been deaccessioned.
     */
    private static String publicPath(DataFile dataFile) {
        FileMetadata fileMetadata = dataFile.getFileMetadatas().stream()
                .filter(fm -> fm.getDatasetVersion().isReleased())
                .reduce(null, DataFile::getTheNewerFileMetadata);
        if (fileMetadata == null) {
            return null;
        }
        String directory = fileMetadata.getDirectoryLabel();
        return StringUtil.isEmpty(directory) ? fileMetadata.getLabel() : directory + "/" + fileMetadata.getLabel();
    }
}
