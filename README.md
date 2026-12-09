# AndesStay

AndesStay es el backend de una plataforma para administrar alojamientos y reservas. Está construido con microservicios Java y Spring Boot que se comunican mediante APIs y mensajería.

> Este repositorio contiene el backend. El frontend React mencionado en algunos flujos no está incluido.

## Componentes

| Componente | Puerto local | Función |
| --- | ---: | --- |
| `ms-bff` | `8080` | Punto de entrada para las solicitudes del cliente. |
| `ms-reservations` | `8081` | Gestión de reservas. |
| `ms-catalog` | `8082` | Catálogo y disponibilidad de alojamientos. |
| `msaudit` | `8083` | Registro de eventos de auditoría. |
| `msnofity` | `8084` | Procesamiento de notificaciones y tareas asociadas. |
| `msreport` | `8085` | Reportes e indicadores. |
| PostgreSQL | `5433` | Persistencia de datos. |
| Kafka | `9092` | Eventos para auditoría y reportes. |
| Kafka UI | `8086` | Inspección visual de topics y consumer groups. |
| RabbitMQ | `5672` | Comandos para notificaciones y tareas. |

El BFF recibe las solicitudes del cliente y las deriva al servicio correspondiente. PostgreSQL guarda los datos; Kafka distribuye eventos y RabbitMQ gestiona comandos asíncronos.

## Flujo de una reserva

El frontend no está en este repositorio; el diagrama muestra cómo se comunicaría un cliente web con las APIs disponibles. La creación y la confirmación son solicitudes separadas: al crear, la reserva queda en estado `CREADA`; al confirmarla, se actualiza el estado y se envían comandos a RabbitMQ.

```mermaid
sequenceDiagram
    autonumber
    actor FE as Frontend
    participant BFF as BFF · :8080
    participant RES as Reservas · :8081
    participant CAT as Catálogo · :8082
    participant DB as PostgreSQL
    participant K as Kafka
    participant MQ as RabbitMQ
    participant NOT as Notificaciones · :8084

    Note over FE,DB: 1 · Crear reserva — solicitud síncrona
    FE->>BFF: POST /reservations + JWT
    BFF->>BFF: Valida token y solicitud
    BFF->>RES: POST /api/reservations + JWT
    RES->>CAT: Consulta unidad y disponibilidad
    CAT-->>RES: Datos de unidad, precio y disponibilidad
    RES->>DB: Guarda reserva con estado CREADA
    RES->>K: Publica RESERVATION_CREATED
    RES-->>BFF: Devuelve los datos de la reserva
    BFF-->>FE: Respuesta de creación

    Note over FE,NOT: 2 · Confirmar reserva — HTTP + tareas asíncronas
    FE->>BFF: PUT /reservations/{id}/status · CONFIRMADA + JWT
    BFF->>RES: PUT /api/reservations/{id}/status + JWT
    RES->>DB: Actualiza el estado
    RES->>MQ: housekeeping.ticket → cmd.direct
    RES->>MQ: voucher.gen → cmd.direct
    opt Email habilitado
        RES->>MQ: notification.email → evt.topic
    end
    RES->>K: Publica RESERVATION_STATUS_UPDATED
    RES-->>BFF: Devuelve la reserva actualizada
    BFF-->>FE: Respuesta de confirmación
    MQ--)NOT: Entrega los comandos desde sus colas
    Note over MQ,NOT: msnofity procesa los comandos en segundo plano
```

El recorrido Frontend ↔ BFF ↔ reservas usa HTTP; el backend también consulta el catálogo, persiste los datos y publica eventos. RabbitMQ procesa sus comandos de forma asíncrona: la respuesta al frontend no espera a que housekeeping, voucher o el email terminen.

## Flujo de RabbitMQ

Al confirmar una reserva, `ms-reservations` publica los siguientes comandos. RabbitMQ los enruta por exchange y clave hacia colas distintas:

```mermaid
flowchart LR
    RES[ms-reservations]
    DIRECT[Exchange cmd.direct]
    TOPIC[Exchange evt.topic]
    QH[q.housekeeper]
    QV[q.voucher]
    QE[q.email]
    NOT[msnofity]
    DLX[cmd.dead.dlx]
    DLQ[Colas DLQ]
    RES -->|housekeeping.ticket| DIRECT --> QH
    RES -->|voucher.gen| DIRECT --> QV
    RES -->|notification.email| TOPIC --> QE
    QH --> NOT
    QV --> NOT
    QE --> NOT
    QH -. mensajes rechazados .-> DLX
    QV -. mensajes rechazados .-> DLX
    QE -. mensajes rechazados .-> DLX
    DLX --> DLQ
```

| Comando | Exchange y clave | Cola | Qué hace hoy `msnofity` |
| --- | --- | --- | --- |
| Preparar habitación | `cmd.direct` / `housekeeping.ticket` | `q.housekeeper` | Registra el ticket de housekeeping. |
| Generar voucher | `cmd.direct` / `voucher.gen` | `q.voucher` | Registra la generación del voucher. |
| Enviar email | `evt.topic` / `notification.email` | `q.email` | Envía el correo mediante Resend si las notificaciones están habilitadas. |

Las colas de trabajo son durables y tienen colas de mensajes fallidos (`q.housekeeper.dlq`, `q.voucher.dlq` y `q.email.dlq`). El envío de email está desactivado por defecto; housekeeping y voucher se procesan, pero actualmente sus servicios registran la operación en los logs, no ejecutan una integración externa.

## Uso de Kafka en los microservicios

Kafka se usa para distribuir **eventos de dominio**: hechos que ya ocurrieron, como crear o actualizar una reserva o una unidad. El servicio que origina el cambio publica un evento en un topic y los servicios interesados lo consumen independientemente. Así, auditoría y reportes pueden reaccionar sin que el servicio de origen tenga que invocarlos directamente ni esperar a que terminen su trabajo.

```mermaid
flowchart LR
    RES[ms-reservations] -->|reservations.events| K[(Kafka)]
    RES -->|audit.timeline| K
    CAT[ms-catalog] -->|catalog.events| K
    CAT -->|audit.timeline| K
    K -->|audit.timeline · audit-group| AUD[msaudit]
    K -->|reservations.events · report-group| REP[msreport]
    K -->|catalog.events · report-group| REP
```

| Topic | Quién publica | Eventos publicados | Quién consume |
| --- | --- | --- | --- |
| `reservations.events` | `ms-reservations` | `RESERVATION_CREATED`, `RESERVATION_STATUS_UPDATED` | `msreport` (`report-group`) |
| `catalog.events` | `ms-catalog` | `UNIT_CREATED`, `UNIT_UPDATED`, `UNIT_DELETED` | `msreport` (`report-group`) |
| `audit.timeline` | `ms-reservations`, `ms-catalog` | Los eventos de reservas y catálogo | `msaudit` (`audit-group`) |

Los productores envían eventos JSON tipados (`ReservationEvent` y `UnitEvent`) con `eventType`, el identificador de la entidad, `actor` y `timestamp`; el contenido específico depende del tipo de evento. La clave del mensaje es el ID de la reserva o unidad. Esto permite que los eventos de una misma entidad se asignen a la misma partición y conserven su orden dentro de ella.

En concreto, al crear una reserva o cambiar su estado, `ms-reservations` publica el evento tanto en `reservations.events` como en `audit.timeline`. Al crear, actualizar o eliminar una unidad, `ms-catalog` lo publica en `catalog.events` y en `audit.timeline`. `msaudit` interpreta los eventos de auditoría y guarda sus datos. `msreport` consume eventos de reservas y catálogo y guarda el mensaje para generar un registro de reporte; actualmente no calcula indicadores a partir de él.

Cada consumidor pertenece a un **grupo de consumidores**. `audit-group` y `report-group` mantienen offsets independientes. `report-group` consume los topics de reservas y catálogo; varias instancias del mismo servicio en ese grupo pueden repartirse sus particiones. Los tres topics se crean con 3 particiones, factor de replicación 3, política `delete`, retención de 7 días y límite de 1 GB por partición. Los topics internos de Kafka también usan replicación 3 y requieren al menos 2 réplicas sincronizadas para aceptar escrituras.

En Docker Compose, los servicios se conectan a los tres brokers mediante `KAFKA_HOST=kafka:29092,kafka2:29092,kafka3:29092` en la red interna. Los clientes que corren fuera de Docker pueden usar los listeners de los puertos `9092`, `9093` y `9094`, anunciados mediante `KAFKA_ADVERTISED_HOST`. La configuración usa un ensemble ZooKeeper de tres nodos y tres brokers Kafka. Los servicios no tienen autenticación ni cifrado en el protocolo Kafka. Kafka UI está disponible en el puerto `8086`.

Los seis nodos de Kafka y ZooKeeper se ejecutan como contenedores en el mismo host EC2. Esto demuestra una topología de tres nodos, pero no protege contra la caída de ese host ni equivale a tres instancias EC2 independientes.

Los consumidores validan los eventos y reintentan el procesamiento hasta dos veces después del intento inicial. Si aún falla, registran el topic, partición y offset para que el mensaje defectuoso no detenga el consumo del resto.

### Administración de Kafka

`msaudit` crea los tres topics al iniciar y ofrece endpoints básicos de administración. Estos endpoints no validan un token administrativo; limita el acceso al puerto 8083 a operadores de confianza.

| Operación | Endpoint |
| --- | --- |
| Listar topics y su configuración | `GET /api/kafka/topics` |
| Crear topic (factor de replicación fijo en 3) | `POST /api/kafka/topics` |
| Inspeccionar topic | `GET /api/kafka/topics/{name}` |
| Aumentar particiones (Kafka no permite reducirlas) | `PUT /api/kafka/topics/{name}/partitions` |
| Modificar `retention.ms`, `retention.bytes` o `cleanup.policy` | `PUT /api/kafka/topics/{name}/config` |
| Eliminar topic | `DELETE /api/kafka/topics/{name}` |
| Listar consumer groups | `GET /api/kafka/consumer-groups` |

Ejemplo para crear un topic:

```powershell
$body = @{ name = "demo.events"; partitions = 3 } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "http://localhost:8083/api/kafka/topics" -ContentType "application/json" -Body $body
```

Kafka UI permite inspeccionar y administrar topics y grupos desde el navegador. En EC2, limita el acceso a Kafka UI, al endpoint administrativo y a los puertos externos de Kafka mediante las reglas de red del Security Group. El listener externo usa PLAINTEXT; abre los puertos `9092`-`9094` solo si clientes fuera de Docker los necesitan.

Al cambiar la topología Kafka existente a este ensemble ZooKeeper, los mensajes y offsets del clúster anterior no se migran. Planifica una interrupción y considera los datos del broker anterior descartables antes de levantar esta configuración por primera vez.

Kafka y RabbitMQ tienen propósitos distintos en este proyecto: Kafka distribuye eventos que pueden interesar a varios consumidores; RabbitMQ enruta tareas/comandos concretos, como housekeeping, voucher y email, hacia sus colas de trabajo.

## Requisitos

- Docker Desktop con Docker Compose.
- Para ejecutar un servicio directamente: JDK 17 o superior.
- Opcional: una API key de Resend si se habilitan los correos electrónicos.

## Configuración

El proyecto carga las variables desde `.env` en la raíz. Antes de iniciar, comprueba que estén definidas las necesarias para el entorno de mensajería:

```dotenv
KAFKA_HOST=kafka:29092,kafka2:29092,kafka3:29092
KAFKA_ADVERTISED_HOST=localhost
RABBITMQ_HOST=rabbitmq
RABBITMQ_PORT=5672
RABBITMQ_ERLANG_COOKIE=<valor-local>
RABBITMQ_USER=<usuario-local>
RABBITMQ_PASSWORD=<contraseña-local>
```

Usa una IP o DNS accesible en `KAFKA_ADVERTISED_HOST` si clientes externos se conectarán a Kafka. Si solo se conectan contenedores de Compose, no abras los puertos `9092`-`9094` en el Security Group. Para habilitar el envío de correos, configura `RESEND_API_KEY` y `RESEND_FROM_EMAIL`; el correo está deshabilitado por defecto en Compose.

No publiques credenciales reales ni compartas el archivo `.env`.

## Iniciar con Docker Compose

Desde la raíz del repositorio, inicia primero la mensajería y luego los servicios:

```powershell
docker compose -f docker-compose.messaging.yml up -d
docker compose up -d --build
```

Para comprobar el estado:

```powershell
docker compose -f docker-compose.messaging.yml ps
docker compose ps
```

Cuando terminen de iniciar, el BFF está disponible en `http://localhost:8080`. La consola de RabbitMQ está en `http://localhost:15672`; usa las credenciales configuradas en `.env`.

Para detener los servicios y la mensajería:

```powershell
docker compose down
docker compose -f docker-compose.messaging.yml down
```

Estos comandos conservan los volúmenes de datos. `docker compose down -v` elimina los volúmenes asociados y sus datos.

## Ejecutar un servicio localmente

Inicia primero las dependencias necesarias con Docker Compose. Después, desde la carpeta del servicio, ejecuta el wrapper Maven. Por ejemplo, en PowerShell:

```powershell
cd backend\ms-reservations
.\mvnw.cmd spring-boot:run
```

El mismo patrón sirve para los demás módulos de `backend`.

## Pruebas

Cada servicio Maven tiene sus propias pruebas. Para ejecutar las de un módulo:

```powershell
cd backend\ms-reservations
.\mvnw.cmd test
```

Cambia la carpeta para probar otro servicio.

## Estructura

```text
backend/                    Microservicios Spring Boot
docker-compose.yml          Servicios de aplicación y PostgreSQL
docker-compose.messaging.yml Kafka y RabbitMQ
rabbitmq/                   Configuración de RabbitMQ
scripts/deploy-backend.ps1  Asistente de despliegue
```
