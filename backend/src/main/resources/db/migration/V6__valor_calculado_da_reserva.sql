-- O dono pode ajustar o valor de uma reserva; o calculado pelos Horários fica guardado à parte.
ALTER TABLE reserva ADD COLUMN valor_calculado numeric(10, 2) CHECK (valor_calculado >= 0);

UPDATE reserva SET valor_calculado = valor;

ALTER TABLE reserva ALTER COLUMN valor_calculado SET NOT NULL;
