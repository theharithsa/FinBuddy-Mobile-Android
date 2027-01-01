"""Train the bundled FinBuddy causal language model from synthetic examples only.

Run with Python 3.12, CPU torch 2.7.1 and numpy 2.2.6. No corpus, profile,
network, SDK or inference service is accessed. Export is plain data, never pickle.
"""
from pathlib import Path
import hashlib
import struct

import torch
from torch import nn

ASSET = Path(__file__).resolve().parents[2] / "app/src/main/assets/finbuddy.gru"
# Synthetic FinBuddy questions. Time and expense search terms are bound by the client.
QUESTIONS = {
    "Spend": """expenses|my expenses|spending|my spending|total spending|where did my money go|
        where did i spend the most|where did i spend more|how much did i spend|what have i spent|
        how much have i spent|what did i spend|how much am i spending|what are my expenses|
        which category cost the most|my biggest spending category|break down my expenses|
        top categories|my purchases|biggest expenses|what are my top expenses|my spending by category|
        how much did we spend|spending by category|my total expenses|what did we spend|expense breakdown|
        top spending categories|my transactions|what is my spending|what were my expenses""",
    "Review": """which expenses need a category|uncategorized expenses|uncategorised expenses|
        review my expenses|organise my expenses|organize my expenses|other expenses|find missing categories|
        which expenses are uncategorized|help me categorise expenses|review categories|uncategorized purchases|
        expenses to organise|expenses without a category|what needs a category|organise expenses|
        which purchases need a category|show uncategorised expenses|expense cleanup|review other expenses""",
    "Due": """bills|my bills|upcoming bills|what bills are due|bills due|unpaid bills|which bills are unpaid|
        what is still due|what do i owe|how much do i owe|what payments are due|bills and emis|
        what bills do i have to pay|pending payments|pending bills|what bills do i still need to pay|
        what is my next bill|when is my next bill due|which bills are due|what do i need to pay|
        any overdue bills|are any bills overdue|what is due|how much is due|emis due|what bills are left""",
    "Held": """savings|my savings|holdings|savings balance|how much do i have in savings|
        my holdings|total holdings|how much have i got in savings|my investments|what are my savings|
        what are my holdings|break down my savings|where are my savings|my recorded savings|
        how much do i have saved|how much have i saved in total|my assets|what do i have in savings|
        how much is in savings|total savings|savings by type|what is my savings balance""",
    "Income": """income|my income|earnings|total income|money received|my earnings|what was my income|
        how much did i earn|how much have i earned|what is my income|what did i earn|how much came in|
        how much income did i receive|what income did i receive|my income sources|break down my income|
        how much did i make|what did i make|income by source|how much did i receive""",
    "Budget": """budget|budgets|my budgets|budget limits|category limits|am i over budget|how are my budgets|
        how much budget is left|how is my budget|budget check|which budgets are over the limit|
        my budget usage|am i within budget|how much of my budget have i used|remaining budget|
        how much of my budget is left|what is my budget|budget breakdown|my category budgets|
        which categories are over budget|am i on budget|what is left in my budget""",
    "Left": """balance|left after bills|what is left after bills|how much is left after bills|
        how much can i spend after bills|how much do i have left after bills|what is my balance|
        money left after bills|how much do i have left|what do i have left|my balance after bills|
        how much is left to spend|what is left|how much is left|how much can i spend|
        how much is left after expenses and bills|balance after bills|how much will be left after bills""",
    "Net": """cash flow|net cash flow|income minus expenses|how much did i save|how much have i saved|
        what did i save|how much did we save|income vs expenses|what is my cash flow|
        income after spending|what is left after expenses|how much is left after spending|
        how much did i save after spending|what was my cash flow|what is left of my income""",
    "Unknown": """compare last month|pay bills|show me everything|pay my bill|hello there|help|hello|hi|tell me a joke|what is the weather|pay my bills|delete expenses|
        change my budget|i want a loan|buy shares|transfer money|edit my income|invest my savings|
        add a bill|delete my account|other profiles|budget advice|what should i do|how much|
        unknown|weather|my credit score|what should i invest in|show all accounts|add an expense|
        bills and savings|rent|my bank balance|can i afford it|my password|my salary tax""",
}

# Synthetic notes. A consistent prior label can be a private custom category.
NOTES = {
    "Food": "coffee|chai|tea|breakfast|cafe|dinner|lunch|restaurant|pizza|biryani|swiggy|zomato|snacks|bakery|dining|sandwich|coffee shop|food|milk|meal|dosa|idli|takeaway",
    "Transport": "bus|metro|uber|ola|auto|rickshaw|taxi|petrol|fuel|diesel|rapido|cab|parking|commute|toll|metro pass|bus ticket|bike fuel|car wash",
    "Shop": "shopping|groceries|grocery|supermarket|amazon|flipkart|myntra|clothes|shoes|blinkit|bigbasket|market|household groceries|clothing|electronics|zepto|furniture",
    "Fun": "netflix|spotify|cinema|movies|concert|movie|bookmyshow|theatre|gaming|hotstar|streaming|games|movie tickets|music|bowling",
    "Utility": "rent|emi|electricity|power bill|telephone|mobile recharge|gas bill|water bill|broadband|internet|wifi|utilities|recharge|electric bill|electricity bill|mobile bill",
    "Health": "doctor|clinic|dentist|medicines|hospital|pharmacy|medicine|checkup|medical|prescription|lab test|practo|healthcare|physiotherapy|eye exam",
    "Learn": "school|college|course|tuition|university|textbooks|exam fee|school fees|education|books|classes|training|udemy|workshop|school supplies",
    "Trip": "airfare|hotel|flight|airbnb|holiday|vacation|resort|hostel|travel|flight tickets|irctc|railway|train ticket|indigo|airline|trip",
    "Unknown": "payment|shop|order|bill|transfer|paid|bank|cash|misc|other|purchase|upi|test|refund|card|debit|fees|store|expense|pass|ticket|monthly|tickets",
}

# Output slots are filled by Kotlin only after an exact match with the reviewed
# sentence for the evidence. A failed decode never supplies a figure or an action.
RESPONSES = {
    "Spend one": "You recorded one purchase in {top}.",
    "Spend many": "Across {count} purchases, {top} came first at {part}.",
    "Spend majority": "{top} accounted for more than half of spending at {part}.",
    "Spend tied": "Your top two categories were tied at {part} each.",
    "Review one": "One expense has no specific category.",
    "Review many": "You have {count} expenses marked Other or missing a category.",
    "Review done": "All recorded expenses have a specific category.",
    "Spend filtered": "Your search matched {count} purchases.",
    "Spend singleMatch": "Your search matched one purchase.",
    "Due late": "Overdue bills total {part}. The earliest was due on {date}.",
    "Due upcoming": "Your next payment is {part}, due on {date}.",
    "Due settled": "All scheduled bills through this month are paid.",
    "Held one": "Your recorded holding is in {top}.",
    "Held many": "{top} is the largest group at {part}.",
    "Income one": "You recorded one income entry.",
    "Income many": "This comes from {count} income entries.",
    "Budget over": "{top} is over its limit by {part}.",
    "Budget within": "Your budgeted categories have {part} left in total.",
    "Left positive": "This is after {spent} in spending and {due} in unpaid bills.",
    "Left negative": "Spending and unpaid bills exceed recorded income by {part}.",
    "Net positive": "Recorded income exceeded spending by {part} before unpaid bills.",
    "Net flat": "Recorded income matched spending before unpaid bills.",
    "Net negative": "Spending exceeded recorded income by {part}.",
}

def prompts():
    for intent, items in QUESTIONS.items():
        for item in items.split("|"):
            for prefix in ("", "please ", "show me ", "finbuddy ", "can you tell me "):
                yield ["<ask>", *(prefix + item.strip()).split(), "<go>"], [f"<{intent}>"]
    categories = ["<" + name + ">" for name in NOTES if name != "Unknown"] + ["<Custom>"]
    for label, items in NOTES.items():
        for note in items.split("|"):
            for form in ("{}", "{} <unk>", "<unk> {}", "paid for {}", "{} payment", "monthly {}", "{} <unk> <unk>"):
                text = form.format(note).split()
                yield ["<note>", *text, "<none>", "<go>"], [f"<{label}>"]
            # Prior examples can override the generic meaning of a note. The target
            # must copy a retrieved class, including a pointer to a custom category.
            for prior in categories:
                yield ["<note>", *note.split(), "<match>", prior, "<go>"], [prior]
    for fact, sentence in RESPONSES.items():
        # Spending summaries also condition on the retrieved leading category.
        for index in range(18):
            evidence = [categories[index % len(categories)]] if fact.startswith("Spend ") else []
            yield ["<facts>", *evidence, *fact.split(), "<say>"], sentence.split() + ["<end>"]

class Model(nn.Module):
    def __init__(self, size):
        super().__init__()
        self.embed = nn.Embedding(size, 32)
        self.gru = nn.GRU(32, 80, batch_first=True)
        self.head = nn.Linear(80, size)

    def forward(self, ids):
        return self.head(self.gru(self.embed(ids))[0])

def export(model, vocab):
    buf = bytearray(b"FBG1")
    def put_int(n):
        buf.extend(struct.pack(">i", n))
    def put_string(text):
        encoded = text.encode("utf8")
        put_int(len(encoded))
        buf.extend(encoded)
    put_int(len(vocab))
    put_int(model.gru.hidden_size)
    for token in vocab:
        put_string(token)
    put_int(len(RESPONSES))
    for fact, answer in RESPONSES.items():
        put_string(fact)
        put_string(answer)
    # Fold the input projection into the embedding table for fast CPU decoding.
    gru = model.gru
    for weight in [model.embed.weight @ gru.weight_ih_l0.T + gru.bias_ih_l0,
                   gru.weight_hh_l0, gru.bias_hh_l0, model.head.weight, model.head.bias]:
        buf.extend(weight.detach().numpy().astype(">f4").tobytes())
    ASSET.write_bytes(buf)
    print(len(buf), "bytes", hashlib.sha256(buf).hexdigest())

def train():
    torch.manual_seed(43)
    torch.set_num_threads(2)
    torch.use_deterministic_algorithms(True)
    examples = list(prompts())
    vocab = ["<pad>"] + sorted({w for src, dst in examples for w in src + dst})
    ids = {w: i for i, w in enumerate(vocab)}
    maxlen = max(len(a) + len(b) - 1 for a,b in examples)
    x = torch.zeros(len(examples), maxlen, dtype=torch.long)
    y = torch.full_like(x, -100)
    for i,(src,dst) in enumerate(examples):
        x[i,:len(src)+len(dst)-1] = torch.tensor([ids[w] for w in (src+dst)[:-1]])
        y[i,len(src)-1:len(src)+len(dst)-1] = torch.tensor([ids[w] for w in dst])
    model = Model(len(vocab))
    print(len(examples), "examples", len(vocab), "tokens", sum(p.numel() for p in model.parameters()), "parameters")
    opt = torch.optim.AdamW(model.parameters(), lr=0.009)
    for epoch in range(48):
        for batch in torch.randperm(len(x)).split(96):
            end = int((x[batch] != 0).sum(dim=1).max())
            scores = model(x[batch,:end])
            loss = nn.functional.cross_entropy(scores.transpose(1,2), y[batch,:end])
            opt.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
        if epoch % 6 == 5:
            with torch.no_grad():
                wrong = sum(int(((model(x[i:i+96]).argmax(-1) != y[i:i+96]) & (y[i:i+96] != -100)).sum())
                            for i in range(0,len(x),96))
            print(epoch + 1, "training token errors", wrong)
    if wrong:
        raise RuntimeError("Resolve training errors before export")
    export(model.eval(), vocab)

if __name__ == "__main__":
    train()
