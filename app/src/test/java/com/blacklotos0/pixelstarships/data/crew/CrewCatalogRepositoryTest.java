package com.blacklotos0.pixelstarships.data.crew;
import com.blacklotos0.pixelstarships.core.CrewCatalog;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import static org.junit.Assert.*;
public class CrewCatalogRepositoryTest {
    @Test public void realBundledSnapshotParses()throws Exception{
        Path asset=Paths.get("src/main/assets/official-crew-catalog.json");
        if(!Files.isRegularFile(asset))asset=Paths.get("app/src/main/assets/official-crew-catalog.json");
        CrewCatalog c=CrewCatalogRepository.parseCatalog(new String(Files.readAllBytes(asset),StandardCharsets.UTF_8));
        assertEquals(557,c.getCharacterCount());assertEquals(34,c.getCollectionCount());
        assertTrue(c.getCharacters().stream().anyMatch(x->"Helen".equals(x.getNameEn())));
    }
}
