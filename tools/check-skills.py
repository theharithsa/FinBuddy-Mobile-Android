"""Validate Android skill files and require a skill change on pull requests."""

import argparse
from graphlib import TopologicalSorter
import json
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote, urlsplit

from jsonschema import Draft202012Validator, ValidationError
import yaml


ROOT = Path(__file__).resolve().parents[1]
SKILLS = ROOT / "skills"
LINK = re.compile(r"\]\(([^)\s]+)\)")
HEADING = re.compile(r"^#{1,6} (.+)$", re.MULTILINE)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def existing_path(path):
    target = path.resolve()
    require(target.is_relative_to(ROOT) and target.exists(), f"Invalid repository path: {path}")
    return target


def read_skills(catalog):
    definitions = {}
    for entry in catalog["skills"]:
        name = entry["id"]
        path = existing_path(ROOT / entry["path"])
        expected = SKILLS / name / "SKILL.md"
        require(path == expected and name not in definitions, f"Invalid or repeated skill: {entry['path']}")
        parts = path.read_text(encoding="utf-8").split("---\n", 2)
        require(len(parts) == 3 and not parts[0] and parts[2].strip(), f"Missing skill metadata or body: {path}")
        metadata = yaml.safe_load(parts[1])
        require(
            isinstance(metadata, dict) and metadata.get("name") == name
            and metadata.get("description") == entry["description"],
            f"Skill name or description differs from the catalog: {path}",
        )
        definitions[name] = entry

    known_skills = {SKILLS / name / "SKILL.md" for name in definitions}
    require(known_skills and known_skills == set(SKILLS.rglob("SKILL.md")), "Register every SKILL.md in the catalog.")
    for name, entry in definitions.items():
        require(set(entry["dependsOn"]) <= definitions.keys(), f"Unknown skill dependency: {name}")
    tuple(TopologicalSorter({name: entry["dependsOn"] for name, entry in definitions.items()}).static_order())

    for service in catalog["services"]:
        skill = definitions.get(service["skillId"], {})
        require(skill.get("kind") == "service", f"Missing service skill for {service['id']}.")
        for path in [*service["sourcePaths"], *service["entrypoints"], *service["contracts"], service["continuation"]]:
            existing_path(ROOT / path)
    return definitions.keys()


def check_local_links():
    for document in SKILLS.rglob("*.md"):
        for destination in LINK.findall(document.read_text(encoding="utf-8")):
            link = urlsplit(destination)
            if link.scheme or link.netloc:
                continue
            target = existing_path(document.parent / unquote(link.path) if link.path else document)
            if link.fragment:
                headings = HEADING.findall(target.read_text(encoding="utf-8"))
                anchors = {re.sub(r"[^\w -]", "", title.lower()).replace(" ", "-") for title in headings}
                require(unquote(link.fragment) in anchors, f"Missing heading for {destination} in {document}")


def require_skill_update(base, skills):
    diff = subprocess.check_output(
        [
            "git", "diff", "--numstat", "-z", "--no-renames", "--no-ext-diff", "--no-textconv",
            "--ignore-all-space", "--ignore-blank-lines", "--diff-filter=AM", base, "HEAD", "--", "skills",
        ],
        cwd=ROOT, text=True, encoding="utf-8",
    )
    for change in diff.split("\0"):
        if not change:
            continue
        added, removed, filename = change.split("\t", 2)
        path = Path(filename)
        if path.suffix == ".md" and len(path.parts) > 2 and path.parts[1] in skills:
            if added.isdecimal() and removed.isdecimal() and int(added) + int(removed) > 0:
                print(f"Skill update found in {filename}.")
                return
    raise ValueError("Update the affected skill or its Markdown guidance under skills/<skill>/ in this PR.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", help="Git commit to compare with the checked-out PR merge commit.")
    args = parser.parse_args()
    try:
        catalog = read_json(SKILLS / "catalog.json")
        schema = read_json(ROOT / ".github/skills-catalog.schema.json")
        Draft202012Validator(schema).validate(catalog)
        skills = read_skills(catalog)
        check_local_links()
        if args.base:
            require_skill_update(args.base, skills)
        print(f"Validated the catalog, links and {len(skills)} skills.")
    except (OSError, ValueError, ValidationError, yaml.YAMLError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"Skill check failed: {exc}\n")


if __name__ == "__main__":
    main()
