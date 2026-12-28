"""Accepts connections, and drops those that don't show a valid key soon.

Without this, anyone who can reach the server could open connections and leave them idle until no phone gets in.
"""

from __future__ import annotations

import asyncio
import logging
import socket
import ssl
import weakref
from collections.abc import Callable

log = logging.getLogger(__name__)

GRACE = 10.0  # seconds a connection has to finish the handshake, and then to show a valid key
# When a limit is reached, the oldest connection without a key is dropped. The limit per address keeps the
# home network working while someone floods the public address, whose visitors all arrive from localhost.
MAX_WAITING_PER_ADDRESS = 60
MAX_WAITING = 240


class Gate:
    def __init__(self) -> None:
        self._waiting: dict[asyncio.Task, str] = {}  # Oldest first.
        self._trusted: weakref.WeakSet = weakref.WeakSet()
        self._events: dict[asyncio.BaseTransport, asyncio.Event] = {}

    def trust(self, transport: asyncio.BaseTransport | None) -> None:
        """Called for a connection that has shown a valid key: it may stay open."""
        if transport is not None:
            self._trusted.add(transport)
            if event := self._events.get(transport):
                event.set()

    async def serve(self, listener: socket.socket, handler: Callable, tls: ssl.SSLContext) -> None:
        loop = asyncio.get_running_loop()
        try:
            while True:
                try:
                    connection, address = await loop.sock_accept(listener)
                except OSError as error:
                    log.warning("Could not accept a connection: %s", error)
                    await asyncio.sleep(1)
                    continue
                self._make_room(address[0])
                task = loop.create_task(self._admit(connection, handler, tls))
                self._waiting[task] = address[0]
                task.add_done_callback(lambda done: self._waiting.pop(done, None))
        finally:
            for task in list(self._waiting):
                task.cancel()

    def _make_room(self, address: str) -> None:
        same = [task for task, source in self._waiting.items() if source == address]
        if len(same) >= MAX_WAITING_PER_ADDRESS:
            oldest = same[0]
        elif len(self._waiting) >= MAX_WAITING:
            oldest = next(iter(self._waiting))
        else:
            return
        oldest.cancel()
        self._waiting.pop(oldest)

    async def _admit(self, connection: socket.socket, handler: Callable, tls: ssl.SSLContext) -> None:
        transport = None
        try:
            transport, _ = await asyncio.get_running_loop().connect_accepted_socket(
                handler, connection, ssl=tls, ssl_handshake_timeout=GRACE
            )
            event = self._events[transport] = asyncio.Event()
            if transport not in self._trusted:
                await asyncio.wait_for(event.wait(), GRACE)
        except (OSError, asyncio.TimeoutError):  # Includes failed handshakes.
            self._drop(transport, connection)
        except asyncio.CancelledError:
            self._drop(transport, connection)
            raise
        finally:
            self._events.pop(transport, None)

    @staticmethod
    def _drop(transport: asyncio.Transport | None, connection: socket.socket) -> None:
        if transport is not None:
            transport.abort()
        else:
            connection.close()
