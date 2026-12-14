package br.com.vksport;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class FronteirasEntreModulosTests {

  @Test
  void modulosSoDependemDeInterfacesPublicasUnsDosOutros() {
    ApplicationModules.of(BackendApplication.class).verify();
  }
}
