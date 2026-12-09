"""Esplorazione in ampiezza di un modello di macchina a stati, per i test di proprietà.

Ogni stato raggiungibile dallo stato iniziale riceve ogni evento; la prima traccia che
viola un invariante viene restituita, così il test fallisce con la sequenza da riprodurre.
"""

import json
from collections import deque
from collections.abc import Callable, Mapping
from dataclasses import dataclass, field
from typing import Any

State = Any
MAX_STATES = 10_000


@dataclass
class WalkResult:
    """Esito del giro: violazioni con la traccia più corta, stati senza uscita, numero di stati."""

    violations: dict[str, list[str]] = field(default_factory=dict)
    dead_ends: list[str] = field(default_factory=list)
    states: int = 0


def _key(state: State) -> str:
    return json.dumps(state, sort_keys=True, default=str)


def walk(
    init: State,
    events: Mapping[str, Callable[[State], State]],
    rules: Mapping[str, Callable[[State], bool]],
    final: Callable[[State], bool] = lambda _s: False,
) -> WalkResult:
    """Visita tutti gli stati raggiungibili e controlla ``rules`` su ciascuno."""
    result = WalkResult()
    traces = {_key(init): []}
    queue = deque([init])
    while queue:
        state = queue.popleft()
        trace = traces[_key(state)]
        for name, holds in rules.items():
            if name not in result.violations and not holds(state):
                result.violations[name] = trace
        exits = 0
        for event, step in events.items():
            nxt = step(state)
            if _key(nxt) == _key(state):
                continue
            exits += 1
            if _key(nxt) not in traces:
                if len(traces) >= MAX_STATES:
                    raise OverflowError("troppi stati: il modello va astratto")
                traces[_key(nxt)] = [*trace, event]
                queue.append(nxt)
        if exits == 0 and not final(state):
            result.dead_ends.append(_key(state))
    result.states = len(traces)
    return result
