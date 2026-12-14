import os
from pathlib import Path

from flask import Flask, jsonify, render_template, request
from sqlalchemy import Integer, String, Text, create_engine, or_, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column, sessionmaker


BASE_DIR = Path(__file__).resolve().parent
DATA_DIR = BASE_DIR / "datos"
DATA_DIR.mkdir(exist_ok=True)
DEFAULT_DATABASE_URL = f"sqlite:///{(DATA_DIR / 'mtb.db').as_posix()}"
DATABASE_URL = os.getenv("DATABASE_URL", DEFAULT_DATABASE_URL)

engine_options = {"pool_pre_ping": True}
if DATABASE_URL.startswith("sqlite"):
    engine_options["connect_args"] = {"check_same_thread": False}
engine = create_engine(DATABASE_URL, **engine_options)
SessionLocal = sessionmaker(bind=engine, expire_on_commit=False)


class Base(DeclarativeBase):
    pass


class Asset(Base):
    __tablename__ = "activos"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    etiqueta: Mapped[str] = mapped_column(String(80), unique=True, nullable=False)
    numero_serie: Mapped[str] = mapped_column(String(120), unique=True, nullable=False)
    nombre: Mapped[str] = mapped_column(String(120), nullable=False)
    tipo: Mapped[str] = mapped_column(String(60), nullable=False)
    ubicacion: Mapped[str] = mapped_column(String(120), default="", nullable=False)
    estado: Mapped[str] = mapped_column(String(30), default="Operativo", nullable=False)
    notas: Mapped[str] = mapped_column(Text, default="", nullable=False)


app = Flask(__name__)


def asset_json(asset: Asset) -> dict:
    return {
        "id": asset.id,
        "etiqueta": asset.etiqueta,
        "numero_serie": asset.numero_serie,
        "nombre": asset.nombre,
        "tipo": asset.tipo,
        "ubicacion": asset.ubicacion,
        "estado": asset.estado,
        "notas": asset.notas,
    }


def clean_asset_data(data: object, partial: bool = False) -> tuple[dict | None, str | None]:
    if not isinstance(data, dict):
        return None, "Envía los datos como un objeto JSON."

    allowed = {
        "etiqueta", "numero_serie", "nombre", "tipo", "ubicacion", "estado", "notas"
    }
    values = {key: value for key, value in data.items() if key in allowed}
    required = {"etiqueta", "numero_serie", "nombre", "tipo"}
    if not partial:
        missing = [key for key in required if not str(values.get(key, "")).strip()]
        if missing:
            return None, f"Completa los campos obligatorios: {', '.join(missing)}."
    elif not values:
        return None, "Incluye al menos un campo para actualizar."

    for key, value in values.items():
        if not isinstance(value, str):
            return None, f"El campo {key} debe ser texto."
        values[key] = value.strip()
    if not partial:
        values.setdefault("ubicacion", "")
        values.setdefault("estado", "Operativo")
        values.setdefault("notas", "")
    return values, None


@app.get("/")
def inicio():
    return render_template("index.html")


@app.get("/api")
def estado_api():
    return jsonify({"servicio": "MTB | TurboPerformance", "estado": "activo", "version": "1.0"})


@app.get("/api/activos")
def listar_activos():
    query = request.args.get("q", "").strip()
    with SessionLocal() as session:
        statement = select(Asset)
        if query:
            term = f"%{query}%"
            statement = statement.where(
                or_(Asset.etiqueta.ilike(term), Asset.numero_serie.ilike(term), Asset.nombre.ilike(term))
            )
        assets = session.scalars(statement.order_by(Asset.id.desc())).all()
        return jsonify([asset_json(asset) for asset in assets])


@app.get("/api/activos/<int:asset_id>")
def obtener_activo(asset_id: int):
    with SessionLocal() as session:
        asset = session.get(Asset, asset_id)
        if asset is None:
            return jsonify({"error": "Activo no encontrado."}), 404
        return jsonify(asset_json(asset))


@app.post("/api/activos")
def crear_activo():
    values, error = clean_asset_data(request.get_json(silent=True))
    if error:
        return jsonify({"error": error}), 400
    with SessionLocal() as session:
        asset = Asset(**values)
        session.add(asset)
        try:
            session.commit()
        except IntegrityError:
            session.rollback()
            return jsonify({"error": "La etiqueta o el número de serie ya están registrados."}), 409
        session.refresh(asset)
        return jsonify(asset_json(asset)), 201


@app.put("/api/activos/<int:asset_id>")
def actualizar_activo(asset_id: int):
    values, error = clean_asset_data(request.get_json(silent=True), partial=True)
    if error:
        return jsonify({"error": error}), 400
    with SessionLocal() as session:
        asset = session.get(Asset, asset_id)
        if asset is None:
            return jsonify({"error": "Activo no encontrado."}), 404
        for key, value in values.items():
            setattr(asset, key, value)
        try:
            session.commit()
        except IntegrityError:
            session.rollback()
            return jsonify({"error": "La etiqueta o el número de serie ya están registrados."}), 409
        session.refresh(asset)
        return jsonify(asset_json(asset))


@app.delete("/api/activos/<int:asset_id>")
def eliminar_activo(asset_id: int):
    with SessionLocal() as session:
        asset = session.get(Asset, asset_id)
        if asset is None:
            return jsonify({"error": "Activo no encontrado."}), 404
        deleted = asset_json(asset)
        session.delete(asset)
        session.commit()
        return jsonify({"mensaje": "Activo eliminado.", "activo": deleted})


def inicializar_base_de_datos() -> None:
    Base.metadata.create_all(engine)
    with SessionLocal() as session:
        if session.scalar(select(Asset.id).limit(1)) is None:
            session.add_all([
                Asset(etiqueta="TP-MON-001", numero_serie="DEMO-MON-2024-001", nombre="Monitor Dell P2422H", tipo="Monitor", ubicacion="Oficina · Piso 2", estado="Operativo", notas="Activo de demostración"),
                Asset(etiqueta="TP-CPU-014", numero_serie="DEMO-PC-2024-014", nombre="CPU Lenovo ThinkCentre", tipo="CPU", ubicacion="Soporte técnico", estado="En reparación", notas="Activo de demostración"),
                Asset(etiqueta="TP-LAP-008", numero_serie="DEMO-LAP-2024-008", nombre="Laptop HP ProBook", tipo="Laptop", ubicacion="Oficina · Piso 1", estado="Operativo", notas="Activo de demostración"),
            ])
            session.commit()


@app.errorhandler(404)
def pagina_no_encontrada(_error):
    if request.path.startswith("/api/"):
        return jsonify({"error": "Endpoint no encontrado."}), 404
    return render_template("index.html"), 200


inicializar_base_de_datos()


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=int(os.getenv("PORT", "5000")), debug=False)
