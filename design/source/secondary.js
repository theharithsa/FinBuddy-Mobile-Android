// Companion frames. All people, amounts and permissions here are examples.
function secondary(k) {
  const stack = html => '<div class="stack">' + html + '</div>';
  const small = html => '<div class="small muted" style="line-height:1.45">' + html + '</div>';
  const lead = (title, detail) =>
    '<div class="grow"><strong style="font-size:18px">' + title + '</strong>' + small(detail) + '</div>';
  const identity = '<div class="line"><span class="avatar">AR</span>' +
    lead('Asha Rao', 'Personal') + '</div>';
  const menu = (items) => group(items.map(args => row(...args)).join(''));
  const chooser = (title, options) =>
    '<label class="between" style="min-height:50px;gap:6px"><span>' + title + '</span>' +
    '<select aria-label="' + title + '" style="font:inherit;max-width:62%;color:var(--accent);background:var(--surface);border:0;border-radius:10px;padding:10px 4px">' +
    options.map(value => '<option>' + value + '</option>').join('') + '</select></label>';
  const check = (label, on = false) =>
    '<label class="line" style="min-height:48px"><input type="checkbox" style="accent-color:var(--accent);width:21px;height:21px;margin:0" ' +
    (on ? 'checked' : '') + '>' + label + '</label>';
  const expand = (title, contents) =>
    '<details><summary style="cursor:pointer;font-weight:550;padding:14px 0;line-height:1.4">' +
    title + '</summary>' + stack(contents) + '</details>';
  const choices = [
    ['Lavender', '#5b4ba3'], ['Ocean', '#12658a'], ['Forest', '#28664d'], ['Marigold', '#916013'],
    ['Rose', '#9f3d61'], ['Indigo', '#3e4594'], ['Clay', '#a24432'], ['Jade', '#006e63'],
    ['Slate', '#4c5969'], ['Black & white', '#1b1b1b']
  ];
  const swatches = () =>
    '<div style="display:grid;grid-template-columns:repeat(5,1fr);gap:0 2px">' +
    choices.map(([name, color], i) =>
      '<button aria-label="' + name + '" title="' + name + '" data-go="toast:' + name +
      ' palette" style="display:grid;place-items:center;min-height:48px"><span style="background:' + color +
      ';width:34px;height:34px;color:#fff;border-radius:50%;display:grid;place-items:center;' +
      (i ? '' : 'box-shadow:0 0 0 3px var(--surface),0 0 0 5px var(--accent)') +
      '">' + (i ? '' : icon('Check', 20)) + '</span></button>'
    ).join('') + '</div>';

  switch (k) {
    case 'more':
      return page('More',
        group(row('User', 'Asha Rao', 'Personal · Switch profile', 'profiles')) +
        section('Money tools') +
        menu([
          ['Target', 'FinVision', 'Goals and forecasts', 'vision', '', 'purple'],
          ['CalendarDays', 'Bills & EMIs', 'Due and paid', 'bills', '', 'peach'],
          ['Wallet', 'Budgets', 'Category limits', 'budgets', '', 'mint'],
          ['ChartNoAxesCombined', 'Overview', 'Compare months', 'overview', '', 'blue'],
          ['Repeat2', 'Recurring', 'Expense templates', 'templates', '', 'yellow']
        ]) +
        section('Your FinBuddy') +
        menu([
          ['Shapes', 'Categories', '', 'categories', '', 'pink'],
          ['Users', 'People', '', 'people', '', 'blue'],
          ['Settings', 'Settings', 'Display and privacy', 'settings'],
          ['CircleHelp', 'Help center', '', 'help', '', 'mint'],
          ['Sparkles', 'Coming soon', 'Metrics Explorer and KautilyaAI', 'coming', '', 'yellow'],
          ['LogOut', 'Sign out', '', 'welcome']
        ]), 'home', topBtn('Settings', 'settings', 'Settings'));

    case 'profiles':
      return page('Profiles',
        card(identity, 'purple') +
        section('3 of 5 profiles', 'Add profile', 'newProfile') +
        menu([
          ['Check', 'Personal', 'Only you', 'home', 'Active'],
          ['House', 'Rao family', 'Household · Owner', 'members', '', 'mint'],
          ['Tools', 'Studio', 'Business · View only', 'readonly', '', 'blue']
        ]) +
        section('Sharing') +
        menu([
          ['Users', 'Invitations', 'One waiting for you', 'inbox', '', 'peach'],
          ['Layers', 'Archived profiles', 'Restore privately', 'archived']
        ]) + note('Each profile keeps its own records.', 'LockKeyhole'), 'home');

    case 'newProfile':
      return page('New profile', stack(
        field('Profile name', 'Weekend workshop', 'Pencil') +
        card(chooser('Type', ['Business', 'Household']) + chooser('Colour', choices.map(c => c[0]))) +
        note('Your new profile starts empty. You can invite people after you create it.', 'Users') +
        btn('Create profile', 'toast:Profile creation preview', 'Plus')
      ), 'profiles');

    case 'members':
      return page('Rao family',
        card('<div class="line">' + icon('House', 28) + lead('Household', 'You own this profile') + '</div>' +
          expand('Edit profile', field('Name', 'Rao family', 'Pencil') +
            chooser('Type', ['Household', 'Business']) +
            chooser('Colour', ['Jade', ...choices.filter(c => c[0] !== 'Jade').map(c => c[0])]) +
            btn('Save changes', 'toast:Profile changes preview'))) +
        section('Members', 'Invite', 'invite') +
        menu([
          ['User', 'Asha Rao', 'Owner · You', '', '', 'mint'],
          ['User', 'Dev Rao', 'Can edit · 3 tools', 'permissions', '', 'blue']
        ]) +
        section('Pending invitation') +
        card(expand('Tara · tara@example.com', btn('Cancel invitation', 'toast:Invitation cancellation preview', 'X', 'secondary'))) +
        section('Profile access') +
        card(expand('Archive Rao family', small('Members will lose access. You can restore your records privately later.') +
          btn('Archive profile', 'toast:Archive preview', 'Layers', 'secondary'))),
        'profiles', topBtn('Share2', 'invite', 'Invite someone'));

    case 'invite':
    case 'permissions': {
      const editing = k === 'permissions';
      const tools = ['Expenses', 'Income', 'Bills & EMIs', 'Budgets', 'Savings & investments', 'FinVision'];
      const grant = tools.map((tool, i) => check(tool, i === 0 || (editing && (i === 2 || i === 3)))).join('');
      return page(editing ? 'Permissions' : 'Invite someone',
        (editing ? card('<div class="line">' + icon('User') + lead('Dev Rao', 'Rao family') + '</div>', 'mint')
          : field('Email address', 'ira@example.com', 'User')) +
        chooser('Rao family', ['Can edit', 'Can view']) +
        section('Tools to share') +
        stack(card(grant) + (editing ?
          btn('Save permissions', 'members', 'Check') +
          expand('Remove member', small('Dev will lose access to Rao family.') +
            btn('Remove Dev', 'toast:Member removal preview', 'X', 'secondary'))
          : small('Share the private link with Ira. It expires after 7 days.') +
            btn('Create invitation', 'toast:Private link preview · 7 days', 'Share2'))),
        'members');
    }

    case 'inbox':
      return page('Invitations', stack(
        card(stack('<div class="line">' + icon('House', 30) +
          lead('Parents’ home', 'Household · Can view') + '</div>' +
          '<div class="chips"><span class="tag">Expenses</span><span class="tag">Bills & EMIs</span></div>' +
          small('Sent to asha@example.com') +
          btn('Accept invitation', 'toast:Invitation preview', 'Check')), 'purple') +
        note('Sign in with the verified email address that received the invitation.', 'LockKeyhole') +
        btn('Verify my email', 'toast:Email verification preview', '', 'secondary') +
        group(row('Layers', 'Archived profiles', '', 'archived'))
      ), 'profiles');

    case 'archived':
      return page('Archived profiles', stack(
        card(stack('<div class="line">' + icon('House', 26) + lead('First flat', 'Household') + '</div>' +
          small('Only you will have access after restoring. You can invite members again.') +
          btn('Restore privately', 'toast:Private restore preview', 'RefreshCw'))) +
        note('Archived profiles do not count towards your limit of five.', 'Layers')
      ), 'profiles');

    case 'readonly':
      return page('Studio',
        card(stack('<div class="line">' + icon('LockKeyhole') + '<b>Business · View only</b></div>' +
          '<div><div class="amount">' + money(4200) + '</div>' + small('Expenses · December 2026') + '</div>'), 'blue') +
        section('Shared expenses') +
        menu([
          ['Shopping', 'Art supplies', '12 Dec · Added by Neha', '', money(2750), 'pink'],
          ['Wifi', 'Broadband', '5 Dec · Added by Ravi', '', money(1450), 'blue']
        ]) +
        note('The owner shared expenses with you. Ask them to change your access if you need to edit.', 'Users') +
        expand('Leave Studio', small('You will need a new invitation to return.') +
          btn('Leave profile', 'toast:Leave profile preview', 'LogOut', 'secondary')), 'profiles');

    case 'categories':
      return page('Categories',
        tabs([['My categories', 'categories'], ['Community', 'community']]) +
        section('Custom', 'Add category', 'newLabel') +
        group(row('Music', 'Music lessons', 'Private', 'toast:Edit Music lessons', '', 'pink')) +
        section('Default categories') +
        menu([
          ['Dining', 'Food & Dining', '', '', '', 'peach'],
          ['Transport', 'Transportation', '', '', '', 'blue'],
          ['Shopping', 'Shopping'],
          ['Entertainment', 'Entertainment', '', '', '', 'pink'],
          ['Zap', 'Bills & Utilities', '', '', '', 'yellow'],
          ['Health', 'Healthcare', '', '', '', 'mint'],
          ['Education', 'Education'], ['Travel', 'Travel', '', '', '', 'blue'], ['FileText', 'Other']
        ]), 'more', topBtn('Plus', 'newLabel', 'Add category'));

    case 'newLabel':
      return page('Add category', stack(
        field('Category name', 'Gardening', 'Pencil') +
        card(chooser('Icon', ['Water', 'House', 'Shopping', 'Tools', 'Heart']) +
          check('Share with community') + small('Sharing lets others reuse the category name and icon.')) +
        btn('Save category', 'categories', 'Check')
      ), 'categories');

    case 'people':
      return page('People',
        tabs([['My people', 'people'], ['Community', 'community']]) +
        section('Who was it for?') +
        menu([
          ['Heart', 'Mum', 'Family', 'toast:Edit Mum', '', 'pink'],
          ['Child', 'Anya', 'Family', 'toast:Edit Anya', '', 'yellow'],
          ['User', 'Kiran', 'Friend', 'toast:Edit Kiran', '', 'blue']
        ]) +
        note('Adding a name to an expense does not give that person access.', 'LockKeyhole') +
        card(expand('Add a person', field('Name', 'Avi', 'User') + chooser('Relationship', ['Family', 'Friend', 'Other']) +
          chooser('Icon', ['Heart', 'User', 'Child', 'Star']) + check('Share publicly for others to use') +
          btn('Add person', 'toast:New person preview', 'Plus'))) +
        section('Share your records') +
        group(row('Users', 'Manage profiles', 'Invite people to a shared profile', 'profiles')), 'more');

    case 'community':
      return page('Community',
        note('Add a shared label to your Personal profile.', 'Users') +
        section('Categories', 'View mine', 'categories') +
        menu([
          ['Tools', 'Home repairs', 'Add category', 'toast:Home repairs preview', '', 'blue'],
          ['Fitness', 'Sports club', 'Add category', 'toast:Sports club preview', '', 'mint']
        ]) +
        section('People', 'View mine', 'people') +
        menu([
          ['Heart', 'Grandparents', 'Add label', 'toast:Grandparents preview', '', 'pink'],
          ['Users', 'Flatmates', 'Add label', 'toast:Flatmates preview', '', 'peach']
        ]), 'back');

    case 'templates':
      return page('Recurring',
        card(stack('<div class="between"><div>' + small('Weekly · Food & Dining') +
          '<strong style="font-size:19px">Chai and breakfast</strong></div>' + icon('Dining', 28) + '</div>' +
          '<div class="amount">' + money(240) + '</div>' +
          btn('Use template', 'templateExpense', 'Repeat2')), 'purple') +
        note('Review the amount and date each time before saving.', 'CalendarDays') +
        section('Ready to use', 'Create', 'newTemplate') +
        menu([
          ['Wifi', 'Broadband internet', 'Monthly', 'toast:Review the broadband amount', '', 'blue'],
          ['House', 'House rent', 'Monthly', 'toast:Review the rent amount', '', 'yellow'],
          ['Milk', 'Daily milk', 'Food & Dining', 'toast:Review the milk amount', '', 'mint'],
          ['Education', 'School fees', 'Education', 'toast:Review the school fees']
        ]), 'more', topBtn('Plus', 'newTemplate', 'Create template'));

    case 'newTemplate':
      return page('New template', stack(
        field('Name', 'Yoga class', 'Fitness') +
        field('Amount', money(1200), 'Rupee') +
        field('Category', 'Healthcare', 'Health') +
        field('Description', 'Morning batch', 'Pencil') +
        card(chooser('Frequency', ['Monthly', 'Weekly', 'Bi-weekly', 'Quarterly', 'Yearly'])) +
        small('Saving the template will not add an expense.') +
        btn('Create template', 'templates', 'Check')
      ), 'templates');

    case 'settings':
      return page('Settings',
        section('Display') +
        tabs([['Light', 'mode:light'], ['Dark', 'mode:dark'], ['System', 'mode:system']],
          ({light: 0, dark: 1, system: 2})[mode] ?? 2) +
        section('Appearance') +
        card(stack('<div class="between"><b>Palette</b><span class="small muted">Lavender</span></div>' +
          swatches() +
          chooser('Font', ['Google Sans', 'Roboto', 'Lato', 'Lora', 'Open Sans', 'Source Code Pro', 'Source Sans 3', 'Source Serif 4', 'Ubuntu']) +
          small('Appearance applies to this device.'))) +
        section('Account') +
        menu([
          ['LockKeyhole', 'Privacy', 'Usage analytics ' + (analytics ? 'on' : 'off'), 'privacy', '', 'mint'],
          ['Database', 'Developer options', 'API access', 'developer', '', 'blue'],
          ['Users', 'Profiles', 'Personal and shared records', 'profiles'],
          ['LogOut', 'Sign out', '', 'welcome']
        ]), 'more');

    case 'developer':
      return page('Developer options', card(stack(
        '<div class="line">' + icon('Database', 28) + lead('API access', 'Personal profile') + '</div>' +
        small('Create a token to read or update your records from another app.') +
        btn('New token', 'newToken', 'Plus')), 'purple') +
        section('Active tokens') +
        group(row('LockKeyhole', 'Monthly export', 'Read only · Expires 31 Dec', 'revoke', '', 'mint')) +
        note('Keep your tokens private. Revoke any you no longer use.', 'Shield'), 'settings');

    case 'newToken':
      return page('New token', stack(
        field('Name', 'Yearly report', 'FileText') +
        card(chooser('Access', ['Read only', 'Read and write']) +
          chooser('Expires in', ['30 days', '7 days', '90 days', 'Never expires']) +
          check('Include FinVision goals and SIPs')) +
        note('For Personal only. Copy your token when it appears. It will be shown once.', 'LockKeyhole') +
        btn('Generate token', 'toast:Preview only · No token generated', 'Plus')
      ), 'developer');

    case 'revoke':
      return page('Revoke token?', stack(
        card(stack('<div class="line">' + icon('LockKeyhole') + lead('Monthly export', 'Personal · Read only') + '</div>' +
          '<div>Apps using this token will lose access immediately.</div>'), 'peach') +
        btn('Revoke token', 'toast:Preview only · No token revoked', 'X') +
        btn('Keep token', 'developer', '', 'secondary')
      ), 'developer');

    case 'help':
      return page('Help center',
        section('Your first month') +
        menu([
          ['ScanReceipt', 'Log an expense', 'Scan a receipt or type the total', 'add', '', 'peach'],
          ['CalendarDays', 'Record a bill', 'Link an expense you already logged', 'bills', '', 'blue'],
          ['Wallet', 'Set a budget', 'Choose a category limit', 'budgets', '', 'mint'],
          ['Target', 'Plan a goal', 'Estimate your monthly deposits', 'vision']
        ]) +
        section('Your account') +
        menu([
          ['Users', 'Share a profile', '', 'profiles'],
          ['Shield', 'Privacy and security', '', 'privacy', '', 'mint'],
          ['Database', 'API access', '', 'developer', '', 'blue']
        ]), 'more');

    case 'privacy':
      return page('Privacy', stack(
        card(stack(sw('Usage analytics', analytics, 'analytics') +
          small('Optional. You can change this preference at any time.'))) +
        group(row('Users', 'Who has access?', 'Review shared profiles', 'profiles', '', 'blue')) +
        card(expand('Your records', small('Personal records are private. In a shared profile, the owner chooses which tools each member can use.')) +
          expand('Security', small('Use a private invitation link to add a member. Keep sign-in links and API tokens to yourself.')) +
          expand('Data requests', small('The Help Center on myfinbuddy.app explains how to request your data or ask for deletion.'))) +
        btn('Help center', 'help', 'CircleHelp', 'secondary')
      ), 'settings');

    case 'coming':
      return page('Coming soon', stack(
        card('<div class="line">' + icon('ChartNoAxesCombined', 30) + lead('Metrics Explorer', 'Coming soon') + '</div>', 'blue') +
        card('<div class="line">' + icon('Sparkles', 30) + lead('KautilyaAI', 'Coming soon') + '</div>', 'purple') +
        btn('View spending overview', 'overview', 'LayoutDashboard')
      ), 'more');
    default:
      return '';
  }
}
