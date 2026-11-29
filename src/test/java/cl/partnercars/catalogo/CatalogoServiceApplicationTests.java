package cl.partnercars.catalogo;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogoServiceApplicationTests {

    private static final String AUTHORIZATION = "Authorization";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void listarMarcasYVehiculosNoRequiereToken() throws Exception {
        mockMvc.perform(get("/marcas")).andExpect(status().isOk());
        mockMvc.perform(get("/vehiculos")).andExpect(status().isOk());
    }

    @Test
    void crearMarcaSinTokenResponde401() throws Exception {
        mockMvc.perform(post("/marcas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoMarca("Toyota")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void crearMarcaConRolUserResponde403() throws Exception {
        mockMvc.perform(post("/marcas")
                        .header(AUTHORIZATION, TokenPruebas.usuario())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoMarca("Toyota")))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenExpiradoResponde401ConMensaje() throws Exception {
        mockMvc.perform(post("/marcas")
                        .header(AUTHORIZATION, TokenPruebas.expirado())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoMarca("Toyota")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.mensaje").value("El token expiró, inicia sesión nuevamente"));
    }

    @Test
    void crudCompletoDeMarca() throws Exception {
        long id = crearMarca("Mazda");

        mockMvc.perform(get("/marcas/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Mazda"));

        mockMvc.perform(put("/marcas/" + id)
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Mazda\",\"paisOrigen\":\"Japón\",\"logoUrl\":\"https://cdn.partnercars.cl/marcas/mazda-v2.png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logoUrl").value("https://cdn.partnercars.cl/marcas/mazda-v2.png"));

        mockMvc.perform(delete("/marcas/" + id).header(AUTHORIZATION, TokenPruebas.admin()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/marcas/" + id))
                .andExpect(status().isNotFound());
    }

    @Test
    void crearMarcaDuplicadaResponde409() throws Exception {
        crearMarca("Subaru");
        mockMvc.perform(post("/marcas")
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoMarca("subaru")))
                .andExpect(status().isConflict());
    }

    @Test
    void crearVehiculoInvalidoResponde400ConDetalle() throws Exception {
        long idMarca = crearMarca("Peugeot");
        mockMvc.perform(post("/vehiculos")
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"marcaId\":" + idMarca + ",\"modelo\":\"208\",\"anio\":1900,\"precio\":-1,"
                                + "\"kilometraje\":0,\"transmision\":\"Manual\",\"combustible\":\"Bencina\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detalles.anio").exists())
                .andExpect(jsonPath("$.detalles.precio").exists());
    }

    @Test
    void vehiculoConMarcaInexistenteResponde404() throws Exception {
        mockMvc.perform(post("/vehiculos")
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoVehiculo(9999L, "Corolla", null)))
                .andExpect(status().isNotFound());
    }

    @Test
    void vehiculoNaceDisponibleYSeFiltraPorMarcaYEstado() throws Exception {
        long idMarca = crearMarca("Kia");
        long idVehiculo = crearVehiculo(idMarca, "Sportage");

        mockMvc.perform(get("/vehiculos/" + idVehiculo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("DISPONIBLE"))
                .andExpect(jsonPath("$.marca.nombre").value("Kia"));

        mockMvc.perform(put("/vehiculos/" + idVehiculo)
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoVehiculo(idMarca, "Sportage", "RESERVADO")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("RESERVADO"));

        mockMvc.perform(get("/vehiculos").param("marcaId", String.valueOf(idMarca)).param("estado", "RESERVADO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[*].estado", everyItem(is("RESERVADO"))));

        mockMvc.perform(get("/vehiculos").param("estado", "INEXISTENTE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void agregarYEliminarImagenDeUnVehiculo() throws Exception {
        long idVehiculo = crearVehiculo(crearMarca("Hyundai"), "Tucson");

        String respuesta = mockMvc.perform(post("/vehiculos/" + idVehiculo + "/imagenes")
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://cdn.partnercars.cl/vehiculos/tucson-1.jpg\",\"orden\":0}"))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andReturn().getResponse().getContentAsString();
        long idImagen = objectMapper.readTree(respuesta).get("id").asLong();

        mockMvc.perform(get("/vehiculos/" + idVehiculo))
                .andExpect(jsonPath("$.imagenes", hasSize(1)))
                .andExpect(jsonPath("$.imagenes[0].url").value("https://cdn.partnercars.cl/vehiculos/tucson-1.jpg"));

        mockMvc.perform(delete("/vehiculos/" + idVehiculo + "/imagenes/" + idImagen).header(AUTHORIZATION, TokenPruebas.admin()))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/vehiculos/" + idVehiculo + "/imagenes/" + idImagen).header(AUTHORIZATION, TokenPruebas.admin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void eliminarMarcaConVehiculosResponde409() throws Exception {
        long idMarca = crearMarca("Chevrolet");
        long idVehiculo = crearVehiculo(idMarca, "Tracker");

        mockMvc.perform(delete("/marcas/" + idMarca).header(AUTHORIZATION, TokenPruebas.admin()))
                .andExpect(status().isConflict());

        mockMvc.perform(delete("/vehiculos/" + idVehiculo).header(AUTHORIZATION, TokenPruebas.admin()))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/marcas/" + idMarca).header(AUTHORIZATION, TokenPruebas.admin()))
                .andExpect(status().isNoContent());
    }

    private long crearMarca(String nombre) throws Exception {
        return idDe(mockMvc.perform(post("/marcas")
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoMarca(nombre)))
                .andExpect(status().isCreated()));
    }

    private long crearVehiculo(long idMarca, String modelo) throws Exception {
        return idDe(mockMvc.perform(post("/vehiculos")
                        .header(AUTHORIZATION, TokenPruebas.admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cuerpoVehiculo(idMarca, modelo, null)))
                .andExpect(status().isCreated()));
    }

    private String cuerpoMarca(String nombre) {
        return "{\"nombre\":\"" + nombre + "\",\"paisOrigen\":\"Japón\",\"logoUrl\":\"https://cdn.partnercars.cl/marcas/logo.png\"}";
    }

    private String cuerpoVehiculo(long idMarca, String modelo, String estado) {
        String campoEstado = estado == null ? "" : ",\"estado\":\"" + estado + "\"";
        return "{\"marcaId\":" + idMarca + ",\"modelo\":\"" + modelo + "\",\"version\":\"2.0 GLX\",\"anio\":2022,"
                + "\"precio\":18990000,\"kilometraje\":35000,\"transmision\":\"Automática\",\"combustible\":\"Bencina\","
                + "\"descripcion\":\"Único dueño, mantenciones al día\"" + campoEstado + "}";
    }

    private long idDe(ResultActions resultado) throws Exception {
        String respuesta = resultado.andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(respuesta).get("id").asLong();
    }
}
