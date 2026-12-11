# Frontend verification

Manually tested the React frontend with the Java backend and local MySQL demo accounts.

| Check | Observed result |
|---|---|
| Load accounts and history | Both requests returned HTTP 200. The page displayed accounts 1001 and 1002. |
| Deposit ₹1.00 into 1001 | The form showed SUCCESS. The balance increased from ₹4,001.00 to ₹4,002.00. |
| Withdraw ₹1.00 from 1001 | The form showed SUCCESS. The balance decreased from ₹4,002.00 to ₹4,001.00. |
| Transfer ₹1.00 from 1001 to 1002 | After refresh, history showed SUCCESS. The balances were ₹4,000.00 and ₹8,001.00. |
| Transfer ₹4,000.01 from 1001 with ₹4,000.00 available | History showed REJECTED. The balances stayed at ₹4,000.00 and ₹8,001.00. |
| Deposit ₹0.00 | The browser displayed the ₹0.01 minimum and sent no transaction request. |
| Transfer ₹1.00 from 1001 to itself | The form displayed “Choose two different accounts for a transfer.” and sent no transaction request. |