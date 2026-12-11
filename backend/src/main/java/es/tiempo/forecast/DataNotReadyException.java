package es.tiempo.forecast;

public class DataNotReadyException extends RuntimeException {

    public DataNotReadyException() {
        super("Todavía no hay datos del modelo cargados; la primera descarga está en curso");
    }

    public DataNotReadyException(String message) {
        super(message);
    }
}
