import unittest
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from unittest.mock import patch

from scripts.sync_official_crew_catalog import (
    CatalogSyncError,
    _merge_localized_rows,
    _validate_host,
    build_snapshot,
    parse_character_designs,
    parse_collection_designs,
    validate_snapshot,
)


class OfficialCrewCatalogTests(unittest.TestCase):
    def test_parse_character_and_nested_sprite_parts(self):
        xml = b'''<CharacterService><ListAllCharacterDesigns><CharacterDesigns>
        <CharacterDesign CharacterDesignId="1" CharacterDesignName="Laura" CharacterDesignDescription="Captain"
          Hp="2" Pilot="0" Attack="1" Repair="1" Weapon="1" Science="1" Engine="1" Research="1"
          FinalHp="6" FinalPilot="18" FinalAttack="1.9" FinalRepair="1.7" FinalWeapon="4" FinalScience="7"
          FinalEngine="3" FinalResearch="4" MaxCharacterLevel="40" SpecialAbilityType="DeductReload"
          CollectionDesignId="0" ProfileSpriteId="2852">
          <CharacterParts><CharacterPart CharacterPartId="1" CharacterPartName="Head" CharacterPartType="Head" /></CharacterParts>
        </CharacterDesign></CharacterDesigns></ListAllCharacterDesigns></CharacterService>'''
        rows = parse_character_designs(xml)
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0]["id"], "1")
        self.assertEqual(rows[0]["parts"][0]["type"], "Head")

    def test_parse_nested_collection_designs(self):
        xml = b'''<CollectionService><ListAllCollectionDesigns><CollectionDesigns>
        <CollectionDesign CollectionDesignId="1" CollectionName="SavySoda" CollectionDescription="Desc"
          CollectionType="Character" MinCombo="4" MaxCombo="8" EnhancementType="RefreshAbility"
          BaseChance="50" StepChance="10" CooldownTime="0" AbilityName="Fizzy">
          <CollectionDesign CollectionDesignId="2" CollectionName="Cats" CollectionDescription="Cats"
            CollectionType="Character" MinCombo="2" MaxCombo="8" EnhancementType="ResurrectSkill"
            BaseChance="100" StepChance="0" CooldownTime="3200" AbilityName="Nine Lives" />
        </CollectionDesign></CollectionDesigns></ListAllCollectionDesigns></CollectionService>'''
        rows = parse_collection_designs(xml)
        self.assertEqual([row["id"] for row in rows], ["1", "2"])

    def test_merge_localized_rows_by_stable_id(self):
        en = [{"id": "1", "name": "Laura", "description": "Captain"}]
        ru = [{"id": "1", "name": "Лаура", "description": "Капитан"}]
        merged = _merge_localized_rows(en, ru, "characters")
        self.assertEqual(merged[0]["nameEn"], "Laura")
        self.assertEqual(merged[0]["nameRu"], "Лаура")
        with self.assertRaises(CatalogSyncError):
            _merge_localized_rows(en, [{"id": "2", "name": "Лиза", "description": "Капитан"}], "characters")


    def test_build_snapshot_from_mocked_official_api_responses(self):
        settings = b'''<Root><Setting ProductionServer="api.pixelstarships.com" ServerSettingVersion="10"
          CharacterDesignVersion="7" CollectionDesignVersion="3" /></Root>'''
        character_en = b'''<Root><CharacterDesigns><CharacterDesign CharacterDesignId="1" CharacterDesignName="Laura"
          CharacterDesignDescription="Captain" Rarity="Special" GenderType="Female" RaceType="Human"
          CollectionDesignId="1" MinShipLevel="1" Hp="2" Pilot="0" Attack="1" Repair="1" Weapon="1"
          Science="1" Engine="1" Research="1" FinalHp="6" FinalPilot="18" FinalAttack="1.9"
          FinalRepair="1.7" FinalWeapon="4" FinalScience="7" FinalEngine="3" FinalResearch="4"
          MaxCharacterLevel="40" SpecialAbilityType="None" ProfileSpriteId="2852">
          <CharacterParts><CharacterPart CharacterPartId="11" CharacterPartName="Head" CharacterPartType="Head" /></CharacterParts>
        </CharacterDesign></CharacterDesigns></Root>'''
        character_ru = character_en.replace(b'Laura', 'Лаура'.encode()).replace(b'Captain', 'Капитан'.encode())
        collection_en = b'''<Root><CollectionDesigns><CollectionDesign CollectionDesignId="1" CollectionName="SavySoda"
          CollectionDescription="Set" CollectionType="Character" MinCombo="2" MaxCombo="4"
          EnhancementType="RefreshAbility" BaseEnhancementValue="1" StepEnhancementValue="1"
          AbilityName="Fizzy" Argument="1" BaseChance="50" StepChance="10" CooldownTime="0" MaxUse="1"
          TriggerType="None" TriggerArgument="0" TriggerArgumentComparison="0">
          <CollectionDesign CollectionDesignId="2" CollectionName="Cats" CollectionDescription="Cats"
            CollectionType="Character" MinCombo="2" MaxCombo="4" EnhancementType="ResurrectSkill"
            BaseEnhancementValue="1" StepEnhancementValue="1" AbilityName="Nine Lives" Argument="1"
            BaseChance="100" StepChance="0" CooldownTime="10" MaxUse="1" TriggerType="None"
            TriggerArgument="0" TriggerArgumentComparison="0" />
        </CollectionDesign></CollectionDesigns></Root>'''
        collection_ru = collection_en.replace(b'SavySoda', 'Газировка'.encode()).replace(b'Set', 'Набор'.encode())
        def fake_fetch(url, timeout):
            if "SettingService" in url: return settings
            if "CharacterService" in url: return character_ru if "languageKey=ru" in url else character_en
            if "CollectionService" in url: return collection_ru if "languageKey=ru" in url else collection_en
            raise AssertionError(url)
        with patch("scripts.sync_official_crew_catalog._fetch", side_effect=fake_fetch):
            snapshot = build_snapshot(timeout=1)
        self.assertEqual(snapshot["metadata"]["recordCount"], 1)
        self.assertEqual(snapshot["characters"][0]["nameRu"], "Лаура")
        self.assertEqual(snapshot["collections"][0]["nameRu"], "Газировка")
        validate_snapshot(snapshot)

    def test_rejects_unexpected_production_host(self):
        self.assertEqual(_validate_host("api.pixelstarships.com"), "api.pixelstarships.com")
        with self.assertRaises(CatalogSyncError):
            _validate_host("attacker.example")

    def test_validate_snapshot_rejects_missing_collection_link(self):
        character = {
            "id": "1", "nameEn": "Laura", "nameRu": "Лаура", "descriptionEn": "Captain",
            "descriptionRu": "Капитан", "rarity": "Special", "ability": "None", "gender": "Female",
            "race": "Unknown", "collectionId": "9", "parts": [{"id": "1", "name": "Head", "type": "Head"}],
            **{field: "1" for field in ("hp", "pilot", "attack", "repair", "weapon", "science", "engine", "research",
                "finalHp", "finalPilot", "finalAttack", "finalRepair", "finalWeapon", "finalScience", "finalEngine", "finalResearch", "maxLevel")}
        }
        snapshot = {"metadata": {"game": "PSS1", "source": "Official Pixel Starships API", "recordCount": 1,
                                 "collectionRecordCount": 1}, "characters": [character],
                    "collections": [{"id": "1"}]}
        with self.assertRaises(CatalogSyncError):
            validate_snapshot(snapshot)


if __name__ == "__main__":
    unittest.main()
