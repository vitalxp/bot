import asyncio
import os
from contextlib import asynccontextmanager

from fastapi import FastAPI

from .api.account_web import router as account_web_router
from .api.account_portal import router as account_portal_router
from .api.arrivals import router as arrivals_router
from .api.auth import me_router, router as auth_router
from .api.billing import router as billing_router
from .api.devices import router as devices_router, ws_router
from .api.reports import offers_router, reports_router
from .api.telegram import router as telegram_router
from .db import Base, engine
from .scheduler import scheduler_loop
from .services.arrivals import arrivals_loop
from .services.releases import release_loop


@asynccontextmanager
async def lifespan(_: FastAPI):
    Base.metadata.create_all(engine)
    tasks = []
    if os.getenv("TAXICOM_SCHEDULER", "1") == "1":
        tasks = [
            asyncio.create_task(scheduler_loop()),
            asyncio.create_task(arrivals_loop()),
            asyncio.create_task(release_loop()),
        ]
    try:
        yield
    finally:
        for task in tasks:
            task.cancel()
        await asyncio.gather(*tasks, return_exceptions=True)


app = FastAPI(title="TaxiCom API", version="0.1.0", lifespan=lifespan)

for r in (auth_router, me_router, account_web_router, billing_router, devices_router, ws_router,
          offers_router, reports_router, telegram_router, arrivals_router, account_portal_router):
    app.include_router(r)


@app.get("/healthz", tags=["ops"])
def healthz() -> dict:
    return {"status": "ok", "service": "taxicom-api"}
