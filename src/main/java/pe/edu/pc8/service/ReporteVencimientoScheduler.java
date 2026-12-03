
package pe.edu.pc8.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReporteVencimientoScheduler {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(ReporteVencimientoScheduler.class);

    private final ReporteService reporteService;

    public ReporteVencimientoScheduler(
            ReporteService reporteService) {

        this.reporteService = reporteService;
    }

    // ==========================================
    // REVISION AUTOMATICA DE REPORTES VENCIDOS
    // ==========================================

    @Scheduled(
        fixedDelayString = "${app.scheduler.vencimientos-ms:60000}"
    )
    public void revisarReportesVencidos() {

        try {

            LOGGER.info(
                "Iniciando revisión automática de reportes vencidos..."
            );

            reporteService.verificarReportesVencidos();

            LOGGER.info(
                "Finalizó la revisión automática de reportes vencidos."
            );

        } catch (Exception e) {

            LOGGER.error(
                "Error durante la revisión automática de reportes vencidos.",
                e
            );
        }
    }
}
