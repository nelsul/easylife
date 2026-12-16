# EasyLife

An app for a household's groceries: what's still in the fridge and pantry, the shopping list, prices by market from receipts, recipes from what's at home, and photos of the food people made, shared with friends for 24 hours.

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="240" alt="Home: food status, the month's spending, the shopping list and what is running low"><br>Home</td>
    <td align="center"><img src="docs/screenshots/list.png" width="240" alt="Shopping list with the estimated total and the cheapest market"><br>Shopping list and prices</td>
    <td align="center"><img src="docs/screenshots/stock.png" width="240" alt="Stock by place, with expiring and running-low labels"><br>Stock</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/photo-add.png" width="240" alt="Items the AI found in a photo, with amounts to adjust before adding"><br>Add from a photo (AI)</td>
    <td align="center"><img src="docs/screenshots/recipes.png" width="240" alt="Recipes ranked by what the house has"><br>Recipes</td>
    <td align="center"><img src="docs/screenshots/settings.png" width="240" alt="Settings: profile photo and language"><br>Settings</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/home-dark.png" width="240" alt="Home in dark mode"><br>Dark mode</td>
    <td align="center"><img src="docs/screenshots/settings-dark.png" width="240" alt="Settings in dark mode"><br></td>
    <td></td>
  </tr>
</table>

The screenshots are from the iPhone 18 Pro simulator, with test data. The Android app looks the same.

- `api/`: the API in Go. Its contract with the apps: [api/API.md](api/API.md).
- `ios/`: the iOS app (iOS 16 and later).
- `android/`: the Android app (Android 11 and later), 1:1 with iOS. Choices to review: [docs/android-decisions.md](docs/android-decisions.md).
- `design/`: the app icon and the food icons.

How the project is built and run, and its rules: [AGENTS.md](AGENTS.md).
