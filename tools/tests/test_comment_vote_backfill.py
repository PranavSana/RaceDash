"""Migration target validation needs no credentials or service connection."""
import importlib.util
from pathlib import Path

import pytest


def module():
    path = Path(__file__).resolve().parents[1] / 'backfill_comment_votes.py'
    spec = importlib.util.spec_from_file_location('backfill_comment_votes', path)
    value = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(value)
    return value


@pytest.mark.parametrize('project,host,allowed', [('racedash99', '', True),
    ('demo-racedash-community', '127.0.0.1:8080', True), ('demo-racedash-community', 'localhost:8080', True),
    ('demo-racedash-community', '', False), ('demo-racedash-community', 'remote:8080', False),
    ('other-project', '', False), ('other-project', '127.0.0.1:8080', False)])
def test_project_guard_rejects_unintended_resources(project, host, allowed):
    if allowed:
        module().validate_target(project, host)
    else:
        with pytest.raises(ValueError): module().validate_target(project, host)
